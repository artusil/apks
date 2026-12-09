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
