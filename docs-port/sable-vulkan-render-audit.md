# Sable 2.0.5 / NeoVulkanMod 0.5.5-dev+3.1 render audit

Status: **not ported**. The 14:04 crash is `sable$renderSubLevels` failing injection into `renderSectionLayer`. v5's previous culling injection no longer appears as the reported failure; this alone does not validate culling or render correctness.

Bytecode inspection of the exact experimental JARs shows:

* Vulkan's `net.vulkanmod.mixin.chunk.LevelRendererMixin.renderSectionLayer` is a short delegation to `WorldRenderer.renderSectionLayer`, with no local `ShaderInstance` to capture. Sable's `sable$renderSubLevels` has a MixinExtras local shader parameter, and passes it to `SubLevelRenderDispatcher.renderSectionLayer`.
* `VanillaSubLevelRenderDispatcher.renderSectionLayer` dereferences that shader for fog uniforms, sets up effects, iterates sublevels, and calls `VanillaChunkedSubLevelRenderData.renderChunkedSubLevel`. Supplying null or only changing the injection point will not work.
* The chunked renderer calculates pose-dependent transforms and per-section offsets, writes shader uniforms and invokes `VertexBuffer.bind()` / `draw()`. Vulkan does replace `VertexBuffer` with a VBO implementation, but its `VBO.draw()` only issues draw calls; unlike `drawWithShader`, it does not bind a pipeline or upload uniform buffers. Therefore an inserted draw call alone is not evidence that per-sublevel transforms, offsets, fog or pipeline state will work.
* The fancy dispatcher uses Veil shader programs, vertex arrays and staging buffers; its Vulkan support cannot be inferred from the vanilla path.

A real adapter needs a compatible pipeline/vertex format, Vulkan uniform and model transforms for each sublevel and section, layer render state and ordering, upload/lifetime/synchronization handling, and restoration of render state. It must also account for the Sable compile/culling path and the separate layered rendering hook. Runtime testing with this exact mod set and a GPU is still necessary. This audit does not recommend bypassing the injector; it may let startup proceed while making ships invisible or rendering incorrectly.
