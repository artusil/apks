# Veil 4.3.2 dynamic buffers and Vulkan startup

Status: unresolved. The user-provided v10 JVM crash stack identifies
`VeilForgeClient.registerListeners` -> `VeilRenderSystem.init` ->
`VeilRenderer.<init>` -> `DynamicBufferManager.<init>(II)` ->
`GL11C.glGenTextures` -> native access violation. This occurs with the
custom Vulkan renderer and no active OpenGL context. The stack identifies
Veil's OpenGL allocation path, not an out-of-memory failure or a proven
driver defect.

Static inspection of the embedded Veil shows that the constructor creates
maps and then allocates one OpenGL texture per `DynamicBufferType`, constructs
a `DynamicBuffer` for each, and calls its `init`. `VeilRenderer` immediately
passes this manager to `ShaderManager` and also creates framebuffer, post
processing, shader and light managers. Skipping the constructor, returning
zero texture IDs, or disabling all initialization would leave invalid or
missing resources and does not implement Vulkan compatibility.

A real solution needs a Vulkan implementation or a correctly integrated GL
interop path for the dynamic attachments, shader and framebuffer lifecycle,
including synchronization and ownership; retaining Sable functionality also
requires analysis of its downstream consumers. The existing physics GL bridge
is an unintegrated prototype and does not implement this Veil pipeline.
No new JAR or runtime test was made for this issue. Keep backups before opening
existing worlds with experimental builds.

Static follow-up: Veil's five formats are ALBEDO RGBA8, NORMAL RGB8_SNORM,
LIGHT_UV RG8, LIGHT_COLOR RGB8, and DEBUG RGBA16F. Its dynamic framebuffer
and post-processing paths consume these textures, and shader processors use
the active buffer mask. `veil-vulkan-prototype/` now contains an untested,
unintegrated Vulkan image allocation primitive; it is not a crash fix. Exact
three-component format support must be queried, not assumed. Vulkan images
cannot be returned as OpenGL texture IDs to existing consumers.

Further static inspection: the target VulkanMod `VulkanImage.Builder.formatSize`
recognizes only a small format set and returns zero for four of Veil's five
formats. Its image allocation is therefore not yet a safe adapter for those
attachments. `DynamicAttachmentPass` separately implements a color-only
multi-attachment render-pass/framebuffer primitive, not a complete rendering
path. It is uncompiled and untested and requires suitable caller-owned images,
feature/limit checks, pipeline, descriptors, depth and lifecycle integration.

Static scan of the bundled Veil found 135 classes with symbolic references to
LWJGL OpenGL or GlStateManager methods. This is not a count of paths executed at
startup, but demonstrates that replacing the first texture allocation alone
cannot constitute a complete port. The allocation prototype now fails fast
rather than using the known incompatible image-size bookkeeping. A separate
capability-check primitive checks format feature bits and the attachment limit;
it is untested and does not validate the full image creation parameters.
