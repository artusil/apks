package veilbridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.descriptor.UBO;

/** Builds a VulkanMod pipeline from an already converted and compiled shader pair. */
public final class VeilPipelineFactory {
    private VeilPipelineFactory() {}

    /**
     * The caller provides the actual vertex format and configures all UBO
     * suppliers (as ShaderInstanceM does for its legacy shaders). Sampler and
     * descriptor bindings still need to match the shader and runtime. Requires
     * VulkanMod's renderer initialized, a correct MRT mixin and pass integration.
     * The caller owns the returned GraphicsPipeline and retires it only after
     * all GPU uses complete. Compiled SPIR-V remains caller-owned.
     */
    public static GraphicsPipeline create(String name, VertexFormat vertexFormat,
                                           VeilShaderCompiler.Compiled compiled,
                                           Consumer<UBO> configureUniforms) {
        Objects.requireNonNull(name); Objects.requireNonNull(vertexFormat);
        Objects.requireNonNull(compiled); Objects.requireNonNull(configureUniforms);
        UBO ubo = compiled.converter().createUBO();
        configureUniforms.accept(ubo);
        Pipeline.Builder builder = new Pipeline.Builder(vertexFormat, name);
        builder.setUniforms(new ArrayList<>(List.of(ubo)), compiled.converter().getSamplerList());
        builder.setSPIRVs(compiled.vertex(), compiled.fragment());
        return builder.createGraphicsPipeline();
    }
}
