/* Experimental transformation for Sable 2.0.5 + NeoVulkanMod 0.5.5-dev+3.1.
 * Uses the JDK's bundled ASM solely as an offline class-file editing tool. */
import java.nio.file.*;
import jdk.internal.org.objectweb.asm.*;
import static jdk.internal.org.objectweb.asm.Opcodes.*;

public final class PatchSable {
    static final String OWNER = "dev/ryanhcode/sable/mixin/sublevel_render/impl/vanilla/LevelRendererMixin";
    static final String RT = "net/minecraft/client/renderer/RenderType";
    static final String SH = "net/minecraft/client/renderer/ShaderInstance";
    static final String RS = "com/mojang/blaze3d/systems/RenderSystem";
    static final String MATRIX = "Lorg/joml/Matrix4f;";
    static final String CB = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String ARGS = "(L"+RT+";DDD"+MATRIX+MATRIX+CB;
    static final String OLD = ARGS+"L"+SH+";)V", NEW = ARGS+")V";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    static final String LOCAL = "Lcom/llamalad7/mixinextras/sugar/Local;";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("input.class output.class");
        ClassReader reader = new ClassReader(Files.readAllBytes(Path.of(args[0])));
        if (!reader.getClassName().equals(OWNER)) throw new IllegalArgumentException("Unexpected class");
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        int[] found = {0};
        reader.accept(new ClassVisitor(ASM8, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions) {
                MethodVisitor m = super.visitMethod(access, name, desc, sig, exceptions);
                if (!name.equals("sable$renderSubLevels") || !desc.equals(OLD)) return m;
                found[0]++;
                return new MethodVisitor(ASM8, m) {
                    @Override public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                        return descriptor.equals(INJECT) ? null : super.visitAnnotation(descriptor, visible);
                    }
                    @Override public AnnotationVisitor visitParameterAnnotation(int p, String descriptor, boolean visible) {
                        return descriptor.equals(LOCAL) ? null : super.visitParameterAnnotation(p, descriptor, visible);
                    }
                };
            }
            @Override public void visitEnd() {
                if (found[0] != 1) throw new IllegalStateException("Expected exactly one Sable handler");
                MethodVisitor m = super.visitMethod(ACC_PRIVATE, "sable$vulkanRenderSubLevels", NEW, null, null);
                AnnotationVisitor a = m.visitAnnotation(INJECT, true);
                AnnotationVisitor methods = a.visitArray("method"); methods.visit(null, "renderSectionLayer"); methods.visitEnd();
                AnnotationVisitor ats = a.visitArray("at");
                AnnotationVisitor at = ats.visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
                at.visit("value", "TAIL"); at.visitEnd(); ats.visitEnd(); a.visitEnd();
                m.visitCode();
                m.visitVarInsn(ALOAD, 1); m.visitMethodInsn(INVOKEVIRTUAL, RT, "setupRenderState", "()V", false);
                m.visitMethodInsn(INVOKESTATIC, RS, "getShader", "()L"+SH+";", false);
                m.visitLdcInsn("Sable Vulkan render layer shader");
                m.visitMethodInsn(INVOKESTATIC, "java/util/Objects", "requireNonNull", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", false);
                m.visitTypeInsn(CHECKCAST, SH); m.visitVarInsn(ASTORE, 11);
                m.visitVarInsn(ALOAD, 11);
                m.visitFieldInsn(GETSTATIC, "com/mojang/blaze3d/vertex/VertexFormat$Mode", "QUADS", "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;");
                m.visitVarInsn(ALOAD, 8); m.visitVarInsn(ALOAD, 9);
                m.visitMethodInsn(INVOKESTATIC, "net/minecraft/client/Minecraft", "getInstance", "()Lnet/minecraft/client/Minecraft;", false);
                m.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/client/Minecraft", "getWindow", "()Lcom/mojang/blaze3d/platform/Window;", false);
                m.visitMethodInsn(INVOKEVIRTUAL, SH, "setDefaultUniforms", "(Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;"+MATRIX+MATRIX+"Lcom/mojang/blaze3d/platform/Window;)V", false);
                m.visitVarInsn(ALOAD, 11); m.visitMethodInsn(INVOKEVIRTUAL, SH, "apply", "()V", false);
                m.visitVarInsn(ALOAD, 0); m.visitVarInsn(ALOAD, 1); m.visitVarInsn(DLOAD, 2); m.visitVarInsn(DLOAD, 4); m.visitVarInsn(DLOAD, 6);
                m.visitVarInsn(ALOAD, 8); m.visitVarInsn(ALOAD, 9); m.visitVarInsn(ALOAD, 10); m.visitVarInsn(ALOAD, 11);
                m.visitMethodInsn(INVOKESPECIAL, OWNER, "sable$renderSubLevels", OLD, false);
                m.visitVarInsn(ALOAD, 11); m.visitMethodInsn(INVOKEVIRTUAL, SH, "clear", "()V", false);
                m.visitVarInsn(ALOAD, 1); m.visitMethodInsn(INVOKEVIRTUAL, RT, "clearRenderState", "()V", false);
                m.visitInsn(RETURN); m.visitMaxs(0, 0); m.visitEnd(); super.visitEnd();
            }
        }, 0);
        Files.write(Path.of(args[1]), writer.toByteArray());
    }
}
