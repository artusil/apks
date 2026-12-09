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
