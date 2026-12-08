# Work in progress: Chimera against our NeoVulkanMod

This is source from https://github.com/shayangohar/chimera-shaders at commit `8d03ef30dd60a200986859f4bf618bbf2941fe13`, LGPL-3.0-only, with build dependency replaced by the experimental NeoVulkanMod from this repository. Chimera itself is not Iris; it implements support for Iris/OptiFine shaderpacks. This is **not a working port**. The two Vulkan forks have incompatible APIs. `compileJava` is the first diagnostic step, not proof of runtime compatibility. Do not install any JAR from this work until the API, mixins, GPU execution, Sable and Aeronautics compatibility have been addressed and tested. Shader packs and original Iris are not included.

## Initial API adaptation

`PackRawTexture` now imports the actual `net.vulkanmod.vulkan.memory.buffer.StagingBuffer` provided by the target JAR. Verified that `Vulkan.getStagingBuffer()` returns this class and that it has `align(int)` and `copyBuffer(int, ByteBuffer)`. This alone does not establish correct Vulkan synchronization or runtime behavior.

The chunk renderer is not a simple package rename: target `BlockRenderer.renderBlock` takes `(BlockState, BlockPos, Vector3f)`, not Chimera's seven arguments; `FluidRenderer.renderLiquid` also differs and obtains its builder separately. Their mixins need redesigned injection points rather than substituting names. UniformBuffer moved package but has `long` buffer sizes and different APIs; its consumers and descriptor code require adaptation.

Fluid rendering: changed the mixin target to this fork's `build.renderer.FluidRenderer` and the exact overload that receives a `TerrainBufferBuilder`. The callback coerces the Fabric handler to Object and preserves separate AO injection. Bytecode inspection confirmed signatures and fields, but mixin application and rendering have NOT been tested; third-party Fabric fluid handlers may bypass this default overload.

Block context: our fork selects a TerrainBuilder inside renderBlock and can choose a different builder for quad blend modes. The block-position hook now captures position at renderBlock and propagates it to all facing buffers of the actual builder used by bufferQuad. Target signatures and builder array construction were checked against the supplied JAR; mixin application and reentrant rendering are not yet tested. This is experimental and may require handling alternate quad paths.

Texture integration: changed the four references from Reforged `GlTexture` to this fork's `VkGlTexture` after comparing the target JAR's methods. Checked that `glDeleteTextures(int)` skips freeing a null image, preserving the intended alias-detach sequence. Member descriptor checks were extended. This is untested in game and other texture, sampler, synchronization and rendering incompatibilities remain.

The pipeline stencil-format test now uses the same two formats as the private `VulkanImage.hasStencilComponent(int)` in our target JAR (verified against its bytecode). It does not rely on inaccessible VulkanMod internals. Dynamic rendering support and the mixin injection itself remain unverified; this isolated API fix does not make the shader pipeline usable.

Terrain pipeline references now use the actual public `PipelineManager.terrainVertexFormat` field (verified against target JAR). This fixes field resolution only; the terrain-buffer layout and affected DrawBuffers mixin targets still need a complete port and runtime verification.

Terrain adaptation in progress: create a parent `TerrainBuilder` with per-face extended `TerrainBufferBuilder`s, with separate vertex writers per face. Use target's current byte offset when emitting a light-block quad. Constructor, field and methods are checked against target JAR; pack rendering, sorting, mixin targets, concurrency and memory lifetimes are **not** tested and the port is not ready for use.

The target SamplerManager has only flag-based samplers. Introduced a separate Vulkan sampler cache for the richer pack sampling keys, and hooked its cleanup into target SamplerManager teardown (target Vulkan calls that after vkDeviceWaitIdle). The host cache encodes flags in the low byte and mip ceiling in the high byte, as confirmed by getTextureSampler bytecode. In this fork image.getSampler() replaces Reforged's absent GlSampler resolution, which may not reproduce sampler-object behavior. No GPU, pack rendering, teardown, or mixin tests have run; shader pipeline remains incomplete.

Raw textures and custom storage images now call the target VulkanImage constructor with a resource name; ownership of their manually allocated views, sampler and allocation remains with the existing deferred retirement path. Constructor descriptor is checked, but creation and destruction on a real GPU are not tested.

Pack storage buffers now adapt to the host's buffer package and descriptor list. A mutable accessor sets storage usage before allocation; resizing replaces the handle and queues the previous allocation for deferred retirement. Sampler descriptor hooks target the actual VulkanImage.getSampler calls in both descriptor paths. These hooks and resource lifetime are **not yet tested in game**; compilation and descriptor checks do not prove correctness.

Texture uploads now use the target ImageUploadHelper command buffer and submission path; mip readback records its own Vulkan copy and synchronously waits. The atlas upload gate and packed-normal hook target the host implementations. DLSS feature creation uses the host graphics queue and waits for its fence. None of these GPU or injection paths has been exercised in-game.

Settings page now integrates through the target VOptionScreen's page list and button builder rather than the absent Reforged registry. The locked shadow distance uses the target option's active flag. Button layout and screen behavior have not been tested in Minecraft.

Separate AO now targets both calls to the host light pipeline's ARGB multiplyRGB in shadeQuad, instead of a nonexistent Reforged quad method. Only BlockRenderer receives brightness in alpha; other subclasses keep host behavior. The injection and visual results remain untested.

Viewport and scissor interception now targets the host Renderer VK12 calls, with logical dimensions from the active world/output targets; pass resize and cleanup hooks follow the target host lifecycle. Pack image bindings are protected from the host's vanilla shader texture loop. These runtime hooks require in-game validation. The target host has no tessellation pipeline support: programs with tessellation are explicitly rejected rather than silently rendered incorrectly. Geometry-stage constructor hook was adjusted to the target descriptor; geometry remains untested.

CI compileJava succeeded against the selected experimental Vulkan JAR. The host device creation uses a Vulkan 1.2 -> 1.1 feature chain, so the required feature interception now targets that exact call and checks the dynamic-rendering feature as well as the extension. A bytecode reference audit found the previous call target was absent; the new target exists. Compilation alone still does not validate injected behavior or an actual game launch.

A new static bytecode audit checks selected literal injection methods and invocation/field targets on host mixins, including the target bytecode's required call counts. It caught the old terrain-buffer upload method names; those now match the target's two upload reads and one allocation read. The audit is deliberately partial: it does not check Minecraft mixins, locals, field shadows, handler signatures or actual injection/runtime behavior.
