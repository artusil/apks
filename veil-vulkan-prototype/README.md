# Veil dynamic attachment experiment

Not a mod, not a patch, not a working Veil/Vulkan port. `DynamicAttachments`
allocates five VulkanMod images corresponding to Veil 4.3.2's dynamic buffer
internal formats. It has not been compiled or tested. It has no call sites.
No v11 JAR is supplied and v10 still crashes.

Requires the exact checked-in VulkanMod API and LWJGL 3.3.3. Create and free on
its render thread, after backend initialization and before device destruction.
Caller must query Vulkan format features for optimal-tiling sampled and color
attachment use before constructing: in particular three-channel RGB8 formats
may lack support. No fallback/swizzle has been designed. Caller must handle
VulkanImage allocation failure, command submission, image layouts, barriers,
queue ownership and GPU completion before free. This class doesn't associate
images with framebuffers, render passes, shader descriptors or Veil APIs. It
returns VulkanImage objects, never OpenGL texture IDs.

Do not use it in the game: Veil's framebuffer wrappers, buffer clearing,
resize/reload lifetime, shader output locations, post-process samplers and
other OpenGL systems remain unported. More than allocation is required to
preserve rendering. Resize requires a new complete set and retirement of the
old one only after GPU completion; no resize integration exists.

`DynamicAttachmentPass` is a separate, untested color-only Vulkan MRT
render-pass/framebuffer constructor. It takes caller-owned image views and
formats, clears each output and leaves it shader-readable. It cannot render
Veil by itself. There is no depth, draw/pipeline, descriptor binding, shader
output mapping, or Minecraft integration. The caller must respect device limits,
provide matching images, clear values and commands, synchronize all work and
resource destruction, and account for image layout tracking (including
VulkanMod's own tracking). Its external dependencies only address the indicated
same-queue fragment sampling and color output; other usages need explicit
synchronization. Initial UNDEFINED discards previous contents every pass.

Important: static inspection of the checked-in VulkanMod shows its builder's
`formatSize` returns zero for RGB8_SNORM, RG8, RGB8 and RGBA16F. The previous
allocation primitive therefore must not be used in game: its image size
bookkeeping is not compatible with these formats. Fixing this and the builder's
failure cleanup is required before using those allocations. The render-pass
primitive is deliberately independent of that allocator.

`AttachmentSupport.requireColorSampling` checks device color-attachment and
sampled-image features and the attachment-count limit; it does not validate
image-creation parameters, blending support, or allocate images. The existing
allocation prototype now intentionally fails fast for the target builder,
instead of silently creating images with incorrect tracked sizes. No tests or
runtime checks have been run.

`NativeAttachment` is a separate raw Vulkan image/memory/view allocator that
does not depend on VulkanMod's incomplete `formatSize` mapping. It checks
format features, image-format extent/sample support and device-local memory.
It does not create a sampler or descriptors; images start UNDEFINED and the
caller owns layouts, submission, GPU synchronization, device lifetime and
framebuffer retirement. The backing allocation and view are not represented by
VulkanMod's `VulkanImage`. This code is untested in Vulkan and not integrated
into Veil or Minecraft.

`DynamicAttachmentSet` combines the raw image allocator, capability checks,
render pass and framebuffer. It owns and tears down the framebuffer before
its views/images; no resize or GPU waiting is automatic. All five outputs are
always present and their attachment indices are enum order, which is not yet
mapped to Veil shader output locations. There is no game hook, shader, depth,
descriptor set or draw. It does not fix startup and must not be installed.

Update: `DynamicOutputLayout` follows Veil's active-mask order and starts dynamic
outputs at location 1. Veil keeps the main color attachment at location 0; the
set now accepts its caller-owned image view and preserves its contents, and
only allocates active dynamic outputs. This corrects the previous all-five
layout. The render pass still has no depth or game hooks. The caller must
synchronize main color access and provide all render-pass clear values. The
main color view is required to support the checked sampled/color features, a
conservative restriction. The previous all-five set description above is
superseded by this paragraph. No runtime validation has been performed.

`DynamicSampleBindings` creates a nearest/clamped sampler and a descriptor set
for active dynamic images, with consecutive bindings starting at zero. This is
an experimental descriptor convention, not Veil's existing OpenGL sampler API;
shaders and pipeline layouts must explicitly be adapted to it. Before destruction
the caller must wait for GPU work, retire pipelines using the layout, close the
bindings before closing the attachment set, and handle all image transitions.
Not tested or connected to Minecraft.

The render-pass/set constructors optionally accept a caller-owned depth view and
format in DEPTH_STENCIL_ATTACHMENT_OPTIMAL, with load/store of its existing
contents; no VulkanMod depth view is obtained automatically. The caller must
verify depth format features, samples, size and compatible layouts, establish
all dependencies and GPU synchronization, and coordinate depth ownership and
lifetime. The old statements that the pass has no depth are superseded by this
experimental optional attachment; it remains untested and has no game hook.

`VulkanModTarget.create` is an explicit, uncalled adapter for the exact target
VulkanMod `Framebuffer` API: it wraps its color/depth views with the prototype
attachment set after checking extents and tracked layouts. Caller supplies the
matching physical device and must handle render-pass boundaries, GPU-idle and
resize lifetime, device/features, compatible pipelines and all synchronization.
It is not a hook, does not make VulkanMod use the new pass, and has not run in
Minecraft. It must not be invoked from an active render pass.

`SharedBlendAttachments` creates identical per-target blend states for an MRT
pipeline. It is not connected to VulkanMod pipeline creation; the caller must
verify blend support and shader/color-mask semantics. See
`docs-port/veil-vulkan-pipeline-integration.md` for the VulkanMod pipeline
integration blocker identified by bytecode inspection.

The prototype pass uses non-region-scoped dependencies so it does not imply
that arbitrary later sampling is framebuffer-local. These dependencies are
not a complete inter-queue or frames-in-flight synchronization solution.

`VulkanModDynamicPass` is an unconnected RenderPass subclass that records a
begin against the multi-attachment framebuffer and lets VulkanMod's renderer
end it. It deliberately bypasses VulkanMod's one-color framebuffer creation.
It requires an MRT-aware pipeline variant and correct caller-provided pass
boundaries, clear colors, attachment ownership, synchronization and shader
outputs. No mixin/hook constructs or calls it; using it with the stock
single-attachment pipeline is invalid. Its lifecycle and parent render-pass
cleanup have not been tested in-game. Compilation alone does not validate it.

The separate `src/mixin` sources contain an experimental VulkanMod
`GraphicsPipeline.createGraphicsPipeline` hook: only for a
`VulkanModDynamicPass`, they allocate and populate one blend attachment per
output. The sources are not registered in a Mixin config or shipped as a mod;
no render hook uses them. The build compiles them against annotation-only
stubs, excluding stubs from the output; it does not validate injection targets,
Mixin runtime behavior, blend-format capabilities, shader outputs, concurrent
pipeline compilation, or correctness in the game. Identical blend state for all
outputs is only an initial assumption and must be verified against Veil.

`DynamicOutputLayout.fragmentDeclarations` generates the exact Veil 4.3.2
output names and packed locations for a given mask. It does not process a
shader or generate any output values. The experimental pipeline mixin also
rejects blending if any active color format lacks the Vulkan blend feature;
this is fail-closed and still does not prove Veil's blending semantics. Neither
piece is wired to a runtime shader compiler or game hook.

`VeilShaderCompiler` passes **caller-supplied, already Veil-preprocessed**
vertex/fragment source through this VulkanMod's legacy converter and shaderc;
it then checks that SPIR-V directly decorates fragment outputs at each expected
location. This is not Veil preprocessing, does not prove values are written,
validate descriptors or build a graphics pipeline, and rejects output-block or
group-decoration encodings it cannot identify. It has no game call site and
has not been executed. The returned shaderc results must be released exactly
once after pipeline shader modules are created.

`VeilPipelineFactory` feeds already compiled SPIR-V plus the legacy converter's
UBO and sampler descriptions into the checked-in VulkanMod pipeline builder.
A caller must supply the real vertex format and uniform suppliers. It is not
connected to a ShaderInstance, and descriptor routing, material state, shader
preprocessing, pass lifecycle and MRT mixin registration remain unresolved.
The build uses a compile-only VertexFormat declaration, which is not packaged;
this cannot verify compatibility with Minecraft's actual class. No runtime
shader compilation or Vulkan draw has been performed.

`VeilDynamicPreprocessor` calls the **actual embedded Veil 4.3.2**
`DynamicBufferProcessor` and GLSL parser through a restricted Minecraft shader
context, without constructing GL capabilities. It requires actual Minecraft
objects, resolved includes, macros and shared per-program state supplied by a
caller. This covers only that one processor: Veil's shader injection processor,
Sable's registered processors, resource loading, definitions and ordering are
not connected. Unsupported context calls fail explicitly. It is not invoked by
the game and has not been tested; reflection/module access may fail at runtime.
It does not bypass `VeilRenderer` initialization or make v10 start.

`VeilShaderCompiler.compileDynamic` chains the real Veil dynamic-buffer AST
processor (vertex then fragment, sharing program data) to the VulkanMod
converter, shaderc, and output validator. The caller must apply all remaining
Veil and Sable processors, includes and definitions in the correct order;
this path has not been run, has no game hooks and may not be compatible with
VulkanMod's converter. It is not a complete shader port.

`VeilDynamicFrames` is the Vulkan-side stand-in for the bookkeeping in
Veil's `DynamicBufferManager`: one sampled image per dynamic buffer type plus
one cached MRT pass per active mask, with `resetTargets` (deleteFramebuffers)
and `resize` (resizeFramebuffers) semantics. It allocates native memory outside
VulkanMod's image tracking, does no synchronization or layout ownership, is
never called by the game, and does not prevent `VeilRenderer` from creating the
OpenGL manager on startup.

The complete remaining GL surface is inventoried in
`docs-port/veil-vulkan-port-status.md` (134 classes: framebuffer, texture,
buffer/VAO, program, uniform, state/draw), together with which prototype piece
covers which family and what is still missing. It is a static inventory, not a
claim that any of it works.

`VeilGlCallMap` and `docs-port/veil-vulkan-gl-bridge-plan.md` record the
findings that decide the route: VulkanMod already emulates textures,
framebuffers, buffers, programs and render state for `GlStateManager`, but Veil
calls LWJGL directly in 134 classes, so those calls bypass the emulation and hit
a null function table. The table is data only; no transformer exists.

`VeilProgramReflection` is a source-text stand-in for the OpenGL program and
shader reflection VulkanMod does not emulate (`glCreateShader`, `glGetProgrami`,
`glGetActiveUniform`, `glGetUniformLocation`, `glGetAttribLocation`, ...). It
never compiles or links anything, detects no shader errors, does not allocate
GL names through VulkanMod and has no consumer yet. It exists to keep Veil's
uniform-blocker construction from dead-ending in layer 2.

The experimental jar published by CI (`veil-gl-bridge-experimental.jar`, mod id
`veil_gl_bridge`) ships mixins on `GL11C`/`GL12C`/`GL15C`/`GL20C`/`GL30C` that
forward texture, framebuffer, buffer and program calls to VulkanMod's GL
emulation. It is expected to move Veil's crash to the next unsupported call, not
to fix rendering; see the limitations section of
`docs-port/veil-vulkan-gl-bridge-plan.md` before drawing conclusions from a log.
