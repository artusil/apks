package veilbridge;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Calls Veil 4.3.2's actual DynamicBufferProcessor without creating an OpenGL context. */
public final class VeilDynamicPreprocessor {
    private VeilDynamicPreprocessor() {}
    public enum Stage { VERTEX, FRAGMENT }

    /**
     * Invokes only DynamicBufferProcessor, not the full Veil processor chain.
     * Caller must supply the real Veil class loader, Minecraft ResourceLocation
     * and VertexFormat, resolved source, macro environment and a shared mutable
     * customProgramData map for both stages. Includes and Sable's other shader
     * preprocessors must be applied separately in their correct order. No GL
     * capabilities are fabricated: any unexpected context method fails closed.
     * This is unconnected and has not run in Minecraft.
     */
    public static String transform(ClassLoader loader, String source, String shaderName,
                                   Object resourceLocation, Object vertexFormat,
                                   Stage stage, int mask, Map<String, Object> programData,
                                   Map<String, String> inputMacros) throws ReflectiveOperationException {
        Objects.requireNonNull(loader); Objects.requireNonNull(source); Objects.requireNonNull(shaderName);
        Objects.requireNonNull(resourceLocation); Objects.requireNonNull(vertexFormat);
        Objects.requireNonNull(stage); Objects.requireNonNull(programData); Objects.requireNonNull(inputMacros);
        new DynamicOutputLayout(mask); // reject unknown bits
        Class<?> minecraftContext = Class.forName("foundry.veil.api.client.render.shader.processor.ShaderPreProcessor$MinecraftContext", true, loader);
        Class<?> context = Class.forName("foundry.veil.api.client.render.shader.processor.ShaderPreProcessor$Context", true, loader);
        Class<?> processor = Class.forName("foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferProcessor", true, loader);
        Class<?> bufferType = Class.forName("foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType", true, loader);
        Class<?> parser = Class.forName("io.github.ocelot.glslprocessor.api.GlslParser", true, loader);
        Class<?> tree = Class.forName("io.github.ocelot.glslprocessor.api.node.GlslTree", true, loader);
        Class<?> resourceClass = Class.forName("net.minecraft.resources.ResourceLocation", true, loader);
        Class<?> vertexClass = Class.forName("com.mojang.blaze3d.vertex.VertexFormat", true, loader);
        if (!resourceClass.isInstance(resourceLocation) || !vertexClass.isInstance(vertexFormat))
            throw new IllegalArgumentException("Minecraft arguments belong to a different loader or type");
        Map<String, String> macros = new HashMap<>(inputMacros);
        invoke(bufferType.getMethod("addMacros", int.class, Map.class), null, mask, macros);
        Object parsed = invoke(parser.getMethod("preprocessParse", String.class, Map.class), null, source, macros);
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "shaderInstance" -> shaderName;
            case "vertexFormat" -> vertexFormat;
            case "name" -> resourceLocation;
            case "activeBuffers" -> mask;
            case "customProgramData" -> programData;
            case "macros" -> macros;
            case "isSourceFile" -> true;
            case "isVertex" -> stage == Stage.VERTEX;
            case "isFragment" -> stage == Stage.FRAGMENT;
            case "isGeometry", "isTessellationControl", "isTessellationEvaluation" -> false;
            case "typeName" -> stage == Stage.VERTEX ? "vertex" : "fragment";
            case "type" -> stage == Stage.VERTEX ? 0x8B31 : 0x8B30;
            case "toString" -> "Vulkan Veil dynamic shader context (" + stage + ")";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> throw new UnsupportedOperationException("Veil dynamic processor requested unsupported context method " + method.getName());
        };
        Object proxy = Proxy.newProxyInstance(loader, new Class<?>[] { minecraftContext }, handler);
        Object instance = processor.getConstructor().newInstance();
        invoke(processor.getMethod("modify", context, tree), instance, proxy, parsed);
        invoke(tree.getMethod("stripGLMacros", Map.class), null, macros);
        @SuppressWarnings("unchecked") Map<String, String> treeMacros = (Map<String, String>) invoke(tree.getMethod("getMacros"), parsed);
        treeMacros.putAll(macros);
        return (String) invoke(tree.getMethod("toSourceString"), parsed);
    }
    private static Object invoke(Method method, Object receiver, Object... arguments) throws ReflectiveOperationException {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw exception;
        }
    }
}
