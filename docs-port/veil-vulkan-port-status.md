# Veil 4.3.2 GL surface: what a Vulkan port must replace

Static inventory of every class in the embedded `veil-neoforge-1.21.1-4.3.2.jar` and
`sable-neoforge-1.21.1-2.0.5` that calls `gl*` entry points directly. Counts are
distinct entry points referenced per class, not call sites or run coverage.

134 classes total: 127 in Veil, 7 in Sable. Deep packages (terrain vertex format,
editor, texture, uniform) dominate; Sable itself is nearly clean and inherits GL
through Veil.

## Framebuffers and render targets (9 classes)

- `foundry/veil/api/client/render/framebuffer/AdvancedFboRenderAttachment.class`
- `foundry/veil/api/client/render/framebuffer/AdvancedFboTextureAttachment.class`
- `foundry/veil/impl/client/render/framebuffer/AdvancedFboImpl.class`
- `foundry/veil/impl/client/render/framebuffer/AdvancedFboMutableTextureAttachment.class`
- `foundry/veil/impl/client/render/framebuffer/DSAAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/framebuffer/LegacyAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/wrapper/DSAVanillaAdvancedFboWrapper.class`
- `foundry/veil/impl/client/render/wrapper/LegacyVanillaAdvancedFboWrapper.class`
- `foundry/veil/mixin/performance/client/PerformanceRenderTargetMixin.class`

## Textures and samplers (17 classes)

- `foundry/veil/api/client/render/VeilRenderSystem.class`
- `foundry/veil/api/client/render/ext/VeilMultiBind$1.class`
- `foundry/veil/api/client/render/ext/VeilMultiBind$2.class`
- `foundry/veil/api/client/render/framebuffer/AdvancedFboTextureAttachment.class`
- `foundry/veil/api/client/render/texture/ArrayTexture.class`
- `foundry/veil/api/client/render/texture/CubemapTexture.class`
- `foundry/veil/api/client/render/texture/DynamicCubemapTexture.class`
- `foundry/veil/api/client/render/texture/SimpleCubemapTexture.class`
- `foundry/veil/api/client/render/texture/TextureFilter.class`
- `foundry/veil/api/client/util/TextureDownloader.class`
- `foundry/veil/impl/client/editor/TextureInspector$ArrayStorage.class`
- `foundry/veil/impl/client/editor/TextureInspector.class`
- `foundry/veil/impl/client/render/dynamicbuffer/DynamicBufferManager.class`
- `foundry/veil/impl/client/render/framebuffer/AdvancedFboImpl$Wrapper.class`
- `foundry/veil/impl/client/render/light/VoxelShadowGrid.class`
- `foundry/veil/impl/resource/VeilPackResources.class`
- `foundry/veil/mixin/performance/client/PerformanceAbstractTextureMixin.class`

## Buffers, VAOs, vertex input (21 classes)

- `dev/ryanhcode/sable/sublevel/render/fancy/BucketRenderBuffer.class`
- `dev/ryanhcode/sable/sublevel/render/fancy/FancySubLevelCommandBuilder.class`
- `dev/ryanhcode/sable/sublevel/render/staging/DSAStagingBuffer.class`
- `foundry/veil/api/client/necromancer/render/Skin.class`
- `foundry/veil/api/client/render/VeilRenderSystem.class`
- `foundry/veil/api/client/render/light/renderer/InstancedLightRenderer.class`
- `foundry/veil/api/client/render/vertex/VertexArray.class`
- `foundry/veil/api/quasar/particle/RenderStyle.class`
- `foundry/veil/impl/client/editor/ShaderInspector.class`
- `foundry/veil/impl/client/necromancer/render/NecromancerRenderDispatcher.class`
- `foundry/veil/impl/client/render/light/VoxelShadowGrid.class`
- `foundry/veil/impl/client/render/shader/block/DynamicShaderBlockImpl.class`
- `foundry/veil/impl/client/render/shader/block/ShaderBlockImpl$StorageType$1.class`
- `foundry/veil/impl/client/render/shader/block/SizedShaderBlockImpl.class`
- `foundry/veil/impl/client/render/shader/block/WrapperShaderBlockImpl.class`
- `foundry/veil/impl/client/render/vertex/ARBVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/vertex/LegacyVertexAttribBindingBuilder$FloatAttribute.class`
- `foundry/veil/impl/client/render/vertex/LegacyVertexAttribBindingBuilder$IntAttribute.class`
- `foundry/veil/impl/client/render/vertex/LegacyVertexAttribBindingBuilder$LongAttribute.class`
- `foundry/veil/impl/client/render/vertex/LegacyVertexAttribBindingBuilder.class`
- `foundry/veil/mixin/pipeline/client/PipelineVertexBufferMixin.class`

## Shader objects and programs (50 classes)

- `foundry/veil/api/client/render/shader/compiler/CompiledShader.class`
- `foundry/veil/api/client/render/shader/program/ShaderProgram.class`
- `foundry/veil/api/client/render/shader/program/ShaderUniformCache.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$1.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$10.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$11.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$12.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$13.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$14.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$15.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$16.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$17.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$18.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$19.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$2.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$20.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$21.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$22.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$23.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$24.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$25.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$26.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$27.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$28.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$29.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$3.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$30.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$31.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$32.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$33.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$34.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$35.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$36.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$37.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$38.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$39.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$4.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$40.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$41.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$42.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$43.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$5.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$6.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$7.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$8.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$9.class`
- `foundry/veil/impl/client/render/shader/compiler/DirectShaderCompiler.class`
- `foundry/veil/impl/client/render/shader/program/ShaderProgramImpl$CompiledProgram.class`
- `foundry/veil/mixin/shader/client/ShaderInstanceMixin.class`
- `foundry/veil/mixin/shader_recompile/client/ShaderRecompileShaderInstanceMixin.class`

## Uniform upload (48 classes)

- `foundry/veil/api/client/necromancer/render/Skin.class`
- `foundry/veil/api/client/render/shader/program/ShaderProgram.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$1.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$10.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$11.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$12.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$13.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$14.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$15.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$16.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$17.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$18.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$19.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$2.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$20.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$21.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$22.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$23.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$24.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$25.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$26.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$27.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$28.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$29.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$3.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$30.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$31.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$32.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$33.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$34.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$35.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$36.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$37.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$38.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$39.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$4.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$40.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$41.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$42.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$43.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$5.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$6.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$7.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$8.class`
- `foundry/veil/api/client/render/shader/uniform/ShaderUniform$Type$9.class`
- `foundry/veil/forge/compat/sodium/VeilNormalUniform.class`
- `foundry/veil/impl/client/render/shader/uniform/ShaderUniformImpl.class`
- `foundry/veil/impl/client/render/wrapper/VanillaUniformWrapper.class`

## Pipeline state and draws (23 classes)

- `dev/ryanhcode/sable/render/sky_light_shadow/SableSkyLightShadows.class`
- `dev/ryanhcode/sable/render/water_occlusion/WaterOcclusionRenderer.class`
- `foundry/veil/api/client/render/VeilRenderSystem.class`
- `foundry/veil/api/client/render/VeilShaderLimits.class`
- `foundry/veil/api/client/render/framebuffer/FramebufferStack.class`
- `foundry/veil/api/client/render/shader/program/ShaderBlendMode.class`
- `foundry/veil/api/client/render/vertex/VertexArray.class`
- `foundry/veil/impl/client/editor/DeviceInfoViewer.class`
- `foundry/veil/impl/client/editor/ShaderInspector.class`
- `foundry/veil/impl/client/editor/TextureInspector.class`
- `foundry/veil/impl/client/render/framebuffer/DSAAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/framebuffer/LegacyAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/light/VoxelShadowGrid.class`
- `foundry/veil/impl/client/render/pipeline/CullFaceShard.class`
- `foundry/veil/impl/client/render/pipeline/FlagShards.class`
- `foundry/veil/impl/client/render/shader/program/ShaderProgramImpl.class`
- `foundry/veil/impl/client/render/vertex/ARBVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/vertex/DSAVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/vertex/LegacyVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/wrapper/DSAVanillaAdvancedFboWrapper.class`
- `foundry/veil/impl/client/render/wrapper/LegacyVanillaAdvancedFboWrapper.class`
- `foundry/veil/mixin/performance/client/PerformanceRenderTargetMixin.class`
- `foundry/veil/mixin/pipeline/client/PipelineVertexBufferMixin.class`

## Query/introspection and everything else (59 classes)

- `dev/ryanhcode/sable/mixin/sublevel_render/fancy/ProgramMixin.class`
- `dev/ryanhcode/sable/sublevel/render/dispatcher/FancySubLevelRenderDispatcher.class`
- `dev/ryanhcode/sable/sublevel/render/fancy/BucketRenderBuffer.class`
- `dev/ryanhcode/sable/sublevel/render/fancy/FancySubLevelCommandBuilder.class`
- `dev/ryanhcode/sable/sublevel/render/staging/DSAStagingBuffer.class`
- `foundry/veil/api/client/necromancer/render/Skin.class`
- `foundry/veil/api/client/registry/PropertyRegistry$PropertyType.class`
- `foundry/veil/api/client/render/VeilRenderSystem.class`
- `foundry/veil/api/client/render/ext/VeilDebug$2.class`
- `foundry/veil/api/client/render/ext/VeilMultiBind$1.class`
- `foundry/veil/api/client/render/ext/VeilMultiBind$2.class`
- `foundry/veil/api/client/render/framebuffer/AdvancedFboRenderAttachment.class`
- `foundry/veil/api/client/render/framebuffer/AdvancedFboTextureAttachment.class`
- `foundry/veil/api/client/render/shader/ShaderManager$PreProcessorContext.class`
- `foundry/veil/api/client/render/shader/block/ShaderBlock$BufferBinding.class`
- `foundry/veil/api/client/render/shader/compiler/ShaderException.class`
- `foundry/veil/api/client/render/shader/processor/ShaderVersionProcessor.class`
- `foundry/veil/api/client/render/shader/program/ShaderBlendMode$BlendEquation.class`
- `foundry/veil/api/client/render/shader/program/ShaderUniformCache.class`
- `foundry/veil/api/client/render/texture/ArrayTexture.class`
- `foundry/veil/api/client/render/texture/DynamicCubemapTexture.class`
- `foundry/veil/api/client/render/texture/SamplerObject.class`
- `foundry/veil/api/client/render/texture/SimpleCubemapTexture.class`
- `foundry/veil/api/client/render/vertex/VertexArray$DrawUsage.class`
- `foundry/veil/api/client/render/vertex/VertexArray$IndexType.class`
- `foundry/veil/api/client/render/vertex/VertexArray.class`
- `foundry/veil/api/client/render/vertex/VertexArrayBuilder$DataType.class`
- `foundry/veil/api/client/util/TextureDownloader.class`
- `foundry/veil/impl/client/editor/DeviceInfoViewer.class`
- `foundry/veil/impl/client/editor/FramebufferInspector.class`
- `foundry/veil/impl/client/editor/ShaderInspector$SelectedProgram.class`
- `foundry/veil/impl/client/editor/ShaderInspector$TabSource$6.class`
- `foundry/veil/impl/client/editor/ShaderInspector.class`
- `foundry/veil/impl/client/editor/TextureInspector.class`
- `foundry/veil/impl/client/necromancer/render/NecromancerRenderDispatcher.class`
- `foundry/veil/impl/client/render/LayoutSerializer.class`
- `foundry/veil/impl/client/render/framebuffer/AdvancedFboMutableTextureAttachment.class`
- `foundry/veil/impl/client/render/framebuffer/DSAAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/framebuffer/LegacyAdvancedFboImpl.class`
- `foundry/veil/impl/client/render/pipeline/PatchStateShard.class`
- `foundry/veil/impl/client/render/profiler/VeilRenderProfilerImpl$PathEntry.class`
- `foundry/veil/impl/client/render/profiler/VeilRenderProfilerImpl.class`
- `foundry/veil/impl/client/render/shader/block/ShaderBlockImpl$StorageType$2.class`
- `foundry/veil/impl/client/render/shader/compiler/DirectShaderCompiler.class`
- `foundry/veil/impl/client/render/shader/processor/SodiumShaderProcessor$Context.class`
- `foundry/veil/impl/client/render/shader/processor/VanillaShaderProcessor$Context.class`
- `foundry/veil/impl/client/render/shader/program/DynamicShaderProgramImpl$PreProcessorContext.class`
- `foundry/veil/impl/client/render/shader/program/ShaderProgramImpl$CompiledProgram.class`
- `foundry/veil/impl/client/render/shader/uniform/ShaderUniformImpl.class`
- `foundry/veil/impl/client/render/vertex/ARBVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/vertex/DSAVertexArray.class`
- `foundry/veil/impl/client/render/vertex/DSAVertexAttribBindingBuilder.class`
- `foundry/veil/impl/client/render/wrapper/DSAVanillaAdvancedFboWrapper.class`
- `foundry/veil/impl/client/render/wrapper/VanillaAdvancedFboWrapper.class`
- `foundry/veil/mixin/performance/client/PerformanceRenderTargetMixin.class`
- `foundry/veil/mixin/pipeline/client/PipelineGlStateManagerMixin.class`
- `foundry/veil/mixin/pipeline/client/PipelineVertexBufferMixin.class`
- `foundry/veil/mixin/shader/client/ShaderInstanceMixin.class`
- `foundry/veil/mixin/shader_recompile/client/ShaderRecompileShaderInstanceMixin.class`

## Reuse and gaps

| Family | Existing prototype piece | Still missing |
|---|---|---|
| framebuffer | `DynamicAttachmentPass`, `DynamicAttachmentSet`, `VulkanModDynamicPass`, `VeilDynamicFrames` | hooking real VulkanMod framebuffer swaps, blit/copy of caller-owned targets |
| texture | `DynamicAttachments`, `NativeAttachment`, `VeilDynamicFrames` | Veil texture registry, sampler cache, upload of vanilla textures, mipmaps |
| buffer/vao | `VeilDynamicFrames` bookkeeping only | vertex input from Veil vertex formats, UBO arena, per-frame descriptor sets |
| shader/program | `VeilDynamicPreprocessor`, `VeilShaderCompiler`, `VeilPipelineFactory`, `DynamicSampleBindings` | program lifecycle, all other Veil/Sable processors, uniform suppliers |
| uniform | `DynamicSampleBindings` descriptors | std140 layouts, per-stage uniform patching, push constants |
| state/draw | `SharedBlendAttachments`, `GraphicsPipelineMrtMixin` (unregistered) | depth/stencil/cull/scissor/color-mask translation and mixing with VulkanMod cache |
| other | — | capability queries and error checks must be answered without a GL context |

## Why v10 still crashes

`VeilForgeClient.registerListeners` builds `VeilRenderer`, whose constructor creates
`DynamicBufferManager` (five `glGenTextures` plus `DynamicBuffer` init), `FramebufferManager`,
`PostProcessingManager`, `LightTextureManager` and `ShaderManager`. VulkanMod opens its window
with `GLFW_NO_API`, so the LWJGL OpenGL function table is null and the first `glGenTextures`
faults. Every family above is reachable from that constructor, so suppressing one call only
moves the crash. The prototype contains construction-time Vulkan equivalents for two families
(framebuffer and dynamic textures) but nothing performs the substitution inside Veil, and no
code path renders Veil output yet.

## Honest status

- No game hook, mixin registration or mod metadata exists for this prototype.
- Nothing here has run inside Minecraft or on a Vulkan device; it is compiled only.
- A working compatibility JAR requires the substitution layer plus the whole `state/draw`
  and `uniform` translation, which is not started.

Generated from the embedded jars on branch `arena/3bc880de-apks`; regenerate after Veil/Sable updates.
