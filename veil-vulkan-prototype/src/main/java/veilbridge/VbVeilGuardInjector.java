package veilbridge;

import java.io.InputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Writes one guard mixin's handlers into the vanilla class it protects.
 *
 * <p>This is the {@code foundry.veil.guard} equivalent of what Mixin does for a
 * {@code @Redirect}, done by hand because the timing is not Mixin's timing: the
 * guard has to be written while the class already contains the handler copied in
 * by the Veil mixin, and before that mixin's own injectors run over the class (see
 * {@link VbVeilGuardPlugin}). Every handler records a breadcrumb and then either
 * forwards to {@link VeilGlShim} or logs a hint - the same bodies the
 * {@code veilbridge.guard} layer uses, because the generator writes both.
 *
 * <p>A guarded call is an {@code invokestatic} to LWJGL or {@code GlStateManager},
 * and the generated handler has exactly that call's descriptor, so the rewrite is
 * one instruction for one instruction: the original call node becomes a call to a
 * private static copy of the handler in the target class. Nothing moves on the
 * operand stack, and a method that does not contain the expected call is left
 * exactly as it was - the generated {@code require = 0} semantics.
 *
 * <p>The site table is read from the generated {@code veil$sites} constant rather
 * than from the {@code @Redirect} annotations: it survives a compile without
 * annotation processing, and a reflective failure there would disable the whole
 * layer silently.
 *
 * <p>Deliberately fail-soft: anything unexpected throws, the plugin logs it and the
 * call stays untouched, which is how the client behaved before this layer existed.
 */
final class VbVeilGuardInjector {

    private static final String HANDLER_PREFIX = "veil$veil$guard$";
    private static final String SITES_CONSTANT = "veil$sites";

    private VbVeilGuardInjector() {
    }

    static int inject(String targetClassName, ClassNode targetClass, String guardClassName)
            throws Exception {
        ClassNode guard = readClass(guardClassName);
        String sites = constant(guard, SITES_CONSTANT);
        if (sites == null || sites.isEmpty()) {
            throw new IllegalStateException(guardClassName + " has no generated site table");
        }
        String targetInternal = targetClassName.replace('.', '/');
        int applied = 0;
        for (String entry : sites.split("\\|")) {
            String[] halves = entry.split(">", 2);
            String methodSpec = halves[0];
            String[] callParts = halves[1].split(";", 3);
            String callOwner = callParts[0];
            String callSpec = callParts[1];
            int ordinal = Integer.parseInt(callParts[2]);

            int paren = callSpec.indexOf('(');
            String callName = callSpec.substring(0, paren);
            String callDesc = callSpec.substring(paren);
            String callee = (callOwner.startsWith("GL") || callOwner.startsWith("ARB")
                    || callOwner.startsWith("KHR") || callOwner.startsWith("NV")
                    ? "org/lwjgl/opengl/" + callOwner
                    : "com/mojang/blaze3d/platform/" + callOwner);

            String handlerName = handlerFor(guard, callDesc, ordinal);
            if (handlerName == null) {
                continue;
            }
            MethodNode method = findMethod(targetClass, methodSpec, callDesc);
            if (method == null) {
                continue;
            }
            AbstractInsnNode call = nthCall(method, callee, callName, callDesc, ordinal);
            if (call == null) {
                continue;
            }
            MethodNode handler = findHandler(guard, handlerName);
            if (handler == null) {
                continue;
            }
            if (!alreadyAdded(targetClass, handler)) {
                MethodNode copy = new MethodNode(Opcodes.ASM9,
                        Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, handler.name, handler.desc,
                        handler.signature,
                        handler.exceptions.toArray(new String[0]));
                handler.accept(copy);
                targetClass.methods.add(copy);
            }
            method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    targetInternal, handler.name, handler.desc, false));
            applied++;
        }
        return applied;
    }

    /** Handler index N of a generated guard, i.e. the one whose call shape matches. */
    private static String handlerFor(ClassNode guard, String callDesc, int ordinal) {
        // The generator numbers its handlers in the same sorted order as the site
        // table and gives each the descriptor of the call it redirects, so the
        // ordinal-th handler with this descriptor is the right one.
        int seen = 0;
        for (MethodNode method : guard.methods) {
            if (!method.name.startsWith(HANDLER_PREFIX) || !method.desc.equals(callDesc)) {
                continue;
            }
            if (seen == ordinal) {
                return method.name;
            }
            seen++;
        }
        return null;
    }

    private static MethodNode findHandler(ClassNode guard, String name) {
        for (MethodNode method : guard.methods) {
            if (method.name.equals(name)) {
                return method;
            }
        }
        return null;
    }

    private static ClassNode readClass(String className) throws Exception {
        String path = "/" + className.replace('.', '/') + ".class";
        try (InputStream stream = VbVeilGuardInjector.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("guard class not packaged: " + className);
            }
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    /** Value of a {@code static final String} compiled into a constant pool entry. */
    private static String constant(ClassNode type, String name) {
        for (FieldNode field : type.fields) {
            if (!field.name.equals(name)) {
                continue;
            }
            if (field.value instanceof String value) {
                return value;
            }
        }
        return null;
    }

    private static MethodNode findMethod(ClassNode type, String spec, String callDesc) {
        String name = spec;
        String desc = callDesc;
        int paren = spec.indexOf('(');
        if (paren > 0) {
            name = spec.substring(0, paren);
            desc = spec.substring(paren);
        }
        for (MethodNode method : type.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean alreadyAdded(ClassNode type, MethodNode handler) {
        for (MethodNode method : type.methods) {
            if (method.name.equals(handler.name) && method.desc.equals(handler.desc)) {
                return true;
            }
        }
        return false;
    }

    private static AbstractInsnNode nthCall(MethodNode method, String owner, String name,
                                            String desc, int ordinal) {
        int seen = 0;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null;
             insn = insn.getNext()) {
            if (!(insn instanceof MethodInsnNode call)) {
                continue;
            }
            if (call.getOpcode() != Opcodes.INVOKESTATIC
                    || !call.owner.equals(owner)
                    || !call.name.equals(name)
                    || !call.desc.equals(desc)) {
                continue;
            }
            if (seen == ordinal) {
                return call;
            }
            seen++;
        }
        return null;
    }
}
