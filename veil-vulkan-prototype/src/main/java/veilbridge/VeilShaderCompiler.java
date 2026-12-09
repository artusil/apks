package veilbridge;

import java.util.Objects;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import net.vulkanmod.vulkan.shader.SPIRVUtils.SPIRV;
import net.vulkanmod.vulkan.shader.SPIRVUtils.ShaderKind;
import net.vulkanmod.vulkan.shader.converter.GlslConverter;

/** Compiles caller-provided Veil-preprocessed shader sources; no Minecraft hook. */
public final class VeilShaderCompiler {
    private VeilShaderCompiler() {}

    /**
     * Sources must already contain the correct Veil transformations, varyings,
     * output assignments and compatible descriptor conventions. This method
     * does not run Veil's preprocessor. It uses VulkanMod's legacy converter,
     * compiles both stages and checks output locations in the resulting SPIR-V.
     * The converter may not handle a given Veil shader. Returned shaderc results
     * are caller-owned and must be closed after creating Vulkan shader modules.
     */
    public static Compiled compile(String name, String veilVertex, String veilFragment, DynamicOutputLayout outputs) {
        Objects.requireNonNull(name); Objects.requireNonNull(veilVertex);
        Objects.requireNonNull(veilFragment); Objects.requireNonNull(outputs);
        GlslConverter converter = new GlslConverter();
        converter.process(veilVertex, veilFragment);
        SPIRV vertex = null, fragment = null;
        try {
            vertex = SPIRVUtils.compileShader(name + ".vert", converter.getVshConverted(), ShaderKind.VERTEX_SHADER);
            fragment = SPIRVUtils.compileShader(name + ".frag", converter.getFshConverted(), ShaderKind.FRAGMENT_SHADER);
            FragmentOutputValidator.requireOutputs(fragment.bytecode(), outputs);
            return new Compiled(converter, vertex, fragment);
        } catch (RuntimeException | Error failure) {
            if (fragment != null) try { fragment.free(); } catch (RuntimeException | Error e) { failure.addSuppressed(e); }
            if (vertex != null) try { vertex.free(); } catch (RuntimeException | Error e) { failure.addSuppressed(e); }
            throw failure;
        }
    }

    public static final class Compiled implements AutoCloseable {
        private final GlslConverter converter;
        private SPIRV vertex, fragment;
        private Compiled(GlslConverter converter, SPIRV vertex, SPIRV fragment) {
            this.converter = converter; this.vertex = vertex; this.fragment = fragment;
        }
        private void requireOpen() { if (vertex == null) throw new IllegalStateException("Shader results closed"); }
        public GlslConverter converter() { requireOpen(); return converter; }
        public SPIRV vertex() { requireOpen(); return vertex; }
        public SPIRV fragment() { requireOpen(); return fragment; }
        @Override public void close() {
            if (vertex == null) return;
            SPIRV v = vertex, f = fragment;
            vertex = fragment = null;
            try { f.free(); } finally { v.free(); }
        }
    }
}
