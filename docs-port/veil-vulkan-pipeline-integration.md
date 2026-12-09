# Veil dynamic-buffer pipeline integration, target VulkanMod build

Status: not integrated. Static inspection of the checked-in custom VulkanMod
and embedded Veil 4.3.2, not an in-game validation.

* Veil places the original color texture at attachment 0, then active dynamic
  buffers packed in enum order; `DynamicBufferProcessor` declares them at
  locations 1, 2, ... . It wraps the original depth attachment as well.
* `Framebuffer` and `RenderPass` in this VulkanMod have one color attachment
  field each. `Renderer.beginRendering` and `PipelineState` use a VulkanMod
  `RenderPass` object, not the raw `VkRenderPass` handle returned by the
  experimental bridge. Merely binding the bridge handle behind the renderer's
  back would leave its state and pipeline cache inconsistent.
* `GraphicsPipeline.createGraphicsPipeline` allocates exactly one
  `VkPipelineColorBlendAttachmentState`. A compatible MRT pipeline needs one
  state per color output and must be keyed by the complete pass/format and
  shader contract. `SharedBlendAttachments` is only a helper for the case
  where identical blend state is correct for all outputs. Feature support for
  blending each format must be checked, and shader output behavior reconciled.
* The repository's experimental Chimera has an MRT pipeline mixin and a
  `RenderPass` subclass for its own dynamic-rendering windows. Its code is a
  useful reference, not a drop-in fix: Chimera is a separate mod, the user saw
  a `ChunkOffset` uniform crash, and its descriptor/shader assumptions and
  lifetime machinery are not the Veil integration.
* Sable also calls Veil shader, framebuffer and vertex-array APIs directly;
  even a functioning dynamic framebuffer path alone will not remove those GL
  dependencies. The existing v10 fails before reaching those paths.

Next implementation must connect a compatible pass abstraction to VulkanMod's
renderer and pipeline cache, compile Veil shader variants with the matching
outputs/descriptors, and route Veil framebuffer, post-processing and Sable
consumers through it. Frame-in-flight resource ownership, layout transitions,
resizing, depth, and shutdown need explicit integration. No compatible mod or
claim of runtime operation follows from compiling the standalone primitives.
