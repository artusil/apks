package veilbridge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Last-resort dispatcher from an LWJGL OpenGL entry point to VulkanMod's shared
 * GL emulation, by reflection.
 *
 * <p>Why reflection instead of direct calls: the guarded call sites name classes
 * and descriptors that VulkanMod only partly implements. {@code VkGlTexture} has
 * one {@code texImage2D} that takes a pointer and one that takes a buffer, but
 * nothing for {@code glTexImage1D}, {@code glTexStorage2D}, cube-map storage or
 * integer sampler state. Writing a branch for each of those into
 * {@link VeilGlShim} would also mean linking every one of them at compile time,
 * and a single renamed method on VulkanMod's side would then fail at class load
 * with {@code NoSuchMethodError} - which is exactly the kind of silent dependency
 * this project keeps tripping over.
 *
 * <p>So the shim calls through here: an overload of the VulkanMod method is
 * picked when the argument types fit, primitives are widened the way Java would
 * widen them, and anything that does not fit falls back to the caller's neutral
 * value. Every failure is a log line, never a native call and never an exception.
 */
public final class VeilGlSink {
    private VeilGlSink() {}

    private static final Map<Class<?>, Class<?>> BOXES = Map.of(
            int.class, Integer.class, long.class, Long.class, float.class, Float.class,
            double.class, Double.class, boolean.class, Boolean.class, byte.class, Byte.class,
            short.class, Short.class, char.class, Character.class);

    private static final Map<String, Class<?>> TYPES = new ConcurrentHashMap<>();
    private static final Map<String, Object> STATIC_FIELDS = new ConcurrentHashMap<>();
    /** Value is a {@link Method}, or {@link #NO_METHOD} when nothing matched. */
    private static final Map<String, Object> METHODS = new ConcurrentHashMap<>();
    private static final Object NO_METHOD = new Object();

    /** VulkanMod classes that own GL emulation, by the name a call site uses. */
    private static final Map<String, String> OWNERS = new HashMap<>();
    static {
        OWNERS.put("GL", "net.vulkanmod.gl.VkGlTexture");
        OWNERS.put("GL11C", "net.vulkanmod.gl.VkGlTexture");
        OWNERS.put("GL12C", "net.vulkanmod.gl.VkGlTexture");
        OWNERS.put("GL13C", "net.vulkanmod.gl.VkGlTexture");
        OWNERS.put("GL14C", "net.vulkanmod.gl.VkGlTexture");
        OWNERS.put("GL20C", "net.vulkanmod.gl.VkGlProgram");
        OWNERS.put("GL30C", "net.vulkanmod.gl.VkGlFramebuffer");
        OWNERS.put("GL15C", "net.vulkanmod.gl.VkGlBuffer");
        OWNERS.put("GL45C", "net.vulkanmod.gl.VkGlBuffer");
        // Everything not listed is resolved by trying the known owners in turn.
    }

    private static final String[] EVERY_OWNER = {
            "net.vulkanmod.gl.VkGlTexture", "net.vulkanmod.gl.VkGlFramebuffer",
            "net.vulkanmod.gl.VkGlBuffer", "net.vulkanmod.gl.VkGlRenderbuffer",
            "net.vulkanmod.gl.VkGlProgram", "net.vulkanmod.gl.GlUtil",
    };

    /**
     * Resolves {@code name} on the VulkanMod class that owns {@code lwjglOwner}
     * and invokes it with the given arguments.
     *
     * @return the call's result, or {@code null} when nothing matched - in which
     *         case the caller's handler returns its own neutral value
     */
    public static Object call(String lwjglOwner, String name, Object... args) {
        Object generated = generate(name, args);
        if (generated != MISS) return generated;

        String hint = OWNERS.get(lwjglOwner);
        if (hint != null) {
            Object result = invoke(hint, name, args);
            if (result != MISS) return result;
        }
        for (String owner : EVERY_OWNER) {
            if (owner.equals(hint)) continue;
            Object result = invoke(owner, name, args);
            if (result != MISS) return result;
        }
        // Nothing in VulkanMod answers this shape. Say which one, once: a silent
        // zero is indistinguishable from a real answer, and the next iteration
        // needs the list of dropped entry points rather than another crash.
        if (MISSES.add(lwjglOwner + "." + name)) {
            VeilGlShim.hint(lwjglOwner + "." + name + " has no VulkanMod counterpart; returning the neutral value");
        }
        return null;
    }

    /** Entry points already reported, so the log names each one once. */
    private static final java.util.Set<String> MISSES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Marker: the method exists nowhere, as opposed to existing and returning null. */
    private static final Object MISS = new Object();

    /**
     * Name generators, which cannot go through the reflective path at all.
     *
     * <p>VulkanMod names these differently from GL: {@code glGenTextures} is
     * {@code genTextureId()}, taking no argument and returning one id, and the
     * buffer-array form {@code glGenTextures(IntBuffer)} does not exist. The sink
     * used to miss all of them and return the neutral value, which left the
     * caller's id array zero-filled - that is how 0.6.3 handed
     * {@code DynamicBufferManager} a texture id of 0 and died in
     * {@code VkGlTexture.texImage2D} on a null {@code boundTexture}. Filling the
     * array is not optional: the ids have to exist in VulkanMod's table before
     * anything binds them.
     */
    private static Object generate(String name, Object[] args) {
        switch (name) {
            case "glGenTextures":
                return fill(args, "genTextureId");
            case "glGenFramebuffers":
                return fill(args, "genFramebufferId");
            case "glGenRenderbuffers":
                return fill(args, "genId");
            case "glGenBuffers":
                return fill(args, "glGenBuffers");
            default:
                return MISS;
        }
    }

    /**
     * Fills an id array from a VulkanMod generator, or returns the single id the
     * {@code (I)I} form expects.
     */
    private static Object fill(Object[] args, String generator) {
        int count = args == null ? 0 : args.length;
        if (count == 0) {
            // glGenTextures(): one id, as int.
            Method method = lookupOwner(generator);
            return method == null ? MISS : invokeMethod(method, generator, new Object[0]);
        }
        Object first = args[0];
        if (first instanceof java.nio.IntBuffer) {
            java.nio.IntBuffer ids = (java.nio.IntBuffer) first;
            Method method = lookupOwner(generator);
            if (method == null) return MISS;
            for (int i = ids.position(); i < ids.limit(); i++) {
                Object id = invokeMethod(method, generator, new Object[0]);
                if (!(id instanceof Number)) return MISS;
                ids.put(i, ((Number) id).intValue());
            }
            return null;
        }
        if (first instanceof int[]) {
            int[] ids = (int[]) first;
            Method method = lookupOwner(generator);
            if (method == null) return MISS;
            for (int i = 0; i < ids.length; i++) {
                Object id = invokeMethod(method, generator, new Object[0]);
                if (!(id instanceof Number)) return MISS;
                ids[i] = ((Number) id).intValue();
            }
            return null;
        }
        // glGenTextures(int count): a bare count, so hand back one id and let the
        // caller decide what the count meant.
        Method method = lookupOwner(generator);
        return method == null ? MISS : invokeMethod(method, generator, new Object[0]);
    }

    /** The generator on whichever VulkanMod class declares it. */
    private static Method lookupOwner(String generator) {
        for (String owner : EVERY_OWNER) {
            Method method = lookup(owner, generator, new Object[0]);
            if (method != null) return method;
        }
        return null;
    }

    private static Object invokeMethod(Method method, String name, Object[] args) {
        try {
            Object target = Modifier.isStatic(method.getModifiers()) ? null
                    : bound(method.getDeclaringClass().getName());
            return method.invoke(target, args);
        } catch (Throwable e) {
            VeilGlShim.hint(name + " via reflection failed: " + rootMessage(e));
            return MISS;
        }
    }

    private static Object invoke(String ownerName, String name, Object[] args) {
        Method method = lookup(ownerName, name, args);
        if (method == null) return MISS;
        try {
            Object target = Modifier.isStatic(method.getModifiers()) ? null : bound(ownerName);
            return method.invoke(target, args);
        } catch (java.lang.reflect.InvocationTargetException e) {
            // VulkanMod rejects a shape it cannot map (an integer upload without a
            // Vulkan format, a cube map through the 2D path, ...). Degrading is the
            // contract of this layer, so say which call and carry on.
            VeilGlShim.hint(name + " rejected by VulkanMod: " + rootMessage(e.getCause()));
            return MISS;
        } catch (Throwable e) {
            VeilGlShim.hint(name + " via reflection failed: " + rootMessage(e));
            return MISS;
        }
    }

    private static Object bound(String ownerName) throws Exception {
        Object value = STATIC_FIELDS.get(ownerName);
        if (value != null) return value;
        Class<?> owner = type(ownerName);
        for (String field : new String[] {"INSTANCE", "instance"}) {
            try {
                Object instance = owner.getDeclaredField(field).get(null);
                STATIC_FIELDS.put(ownerName, instance);
                return instance;
            } catch (NoSuchFieldException ignored) {
                // Try the next conventional name.
            }
        }
        throw new IllegalStateException(ownerName + " has no instance to call through");
    }

    private static Method lookup(String ownerName, String name, Object[] args) {
        String key = ownerName + "#" + name + Arrays.toString(types(args));
        Object cached = METHODS.get(key);
        if (cached == NO_METHOD) return null;
        if (cached != null) return (Method) cached;

        Method best = null;
        int bestCost = Integer.MAX_VALUE;
        for (Class<?> owner = type(ownerName); owner != null; owner = owner.getSuperclass()) {
            for (Method candidate : owner.getMethods()) {
                if (!candidate.getName().equals(name)) continue;
                int cost = cost(candidate.getParameterTypes(), args);
                if (cost >= 0 && cost < bestCost) {
                    best = candidate;
                    bestCost = cost;
                    if (cost == 0) break;
                }
            }
            if (best != null) break;
        }
        METHODS.put(key, best == null ? NO_METHOD : best);
        return best;
    }

    private static Class<?>[] types(Object[] args) {
        Class<?>[] out = new Class<?>[args == null ? 0 : args.length];
        for (int i = 0; i < out.length; i++) out[i] = args[i] == null ? null : args[i].getClass();
        return out;
    }

    /** 0 for an exact match, small numbers for a widening match, -1 for no match. */
    private static int cost(Class<?>[] params, Object[] args) {
        int arity = args == null ? 0 : args.length;
        if (params.length != arity) return -1;
        int cost = 0;
        for (int i = 0; i < params.length; i++) {
            Class<?> param = params[i];
            Object arg = args[i];
            if (arg == null) {
                if (param.isPrimitive()) return -1;
                cost += 2;
                continue;
            }
            Class<?> actual = arg.getClass();
            if (BOXES.get(param) == actual) continue;
            if (param.isAssignableFrom(actual)) { cost += 1; continue; }
            if (widenable(param, actual)) { cost += 3; continue; }
            return -1;
        }
        return cost;
    }

    /** The primitive widenings Java itself performs on an invocation. */
    private static boolean widenable(Class<?> param, Class<?> actual) {
        if (!param.isPrimitive()) return false;
        if (param == int.class) return actual == Long.class ? false : actual == Short.class
                || actual == Byte.class || actual == Character.class;
        if (param == long.class) return actual == Integer.class || actual == Short.class
                || actual == Byte.class || actual == Character.class;
        if (param == float.class) return actual == Integer.class || actual == Long.class
                || actual == Short.class || actual == Byte.class || actual == Character.class;
        if (param == double.class) return actual == Float.class || actual == Integer.class
                || actual == Long.class || actual == Short.class || actual == Byte.class
                || actual == Character.class;
        return false;
    }

    private static Class<?> type(String name) {
        return TYPES.computeIfAbsent(name, key -> {
            try {
                return Class.forName(key);
            } catch (Throwable e) {
                return Missing.class;
            }
        });
    }

    /** Stand-in so a failed lookup is cached instead of retried per frame. */
    private static final class Missing {}

    private static String rootMessage(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
