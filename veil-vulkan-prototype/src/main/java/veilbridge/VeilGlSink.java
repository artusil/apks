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
        return null;
    }

    /** Marker: the method exists nowhere, as opposed to existing and returning null. */
    private static final Object MISS = new Object();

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
