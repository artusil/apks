# Physics Mod Pro / user Vulkan: startup crash investigation

## Observed crash

Windows JVM report: render thread calls `PhysicsMod.loadCloth()` → `net.diebuddies.opengl.Texture.createColoredTexture` → `GL11C.glGetInteger(GL_TEXTURE_BINDING_2D)` → native access violation. The null native dispatch pointer and crash address are consistent with a missing current OpenGL context, not proof that every possible Physics Mod failure has the same cause. No crash report contents, credentials, or user paths are stored here.

## Inspected target

Static inspection of `release/vulkanmod-sable-entity-experimental.jar` shows `WindowMixin.vulkanHint` sets GLFW_CLIENT_API to GLFW_NO_API; its context-related redirects suppress the normal calls and return null GL capabilities. `GlStateManagerM._genTexture`, `_bindTexture`, and `_deleteTexture` delegate to `VkGlTexture`, whose IDs are indices into a Vulkan-side mapping, not OpenGL texture names. The renderer selects a Vulkan device in the reported run.

Consequently, a hidden OpenGL context alone might prevent the first null dispatch, but it does not make Physics Mod's GL textures, buffers, programs, or draw operations visible to Vulkan. IDs, rendering targets, synchronization, GPU selection, lifetime and cleanup need explicit translation or interop. Simply replacing glGetInteger with zero or skipping cloth initialization is not a compatibility implementation.

## Work remaining

1. Inspect the exact Physics Mod Pro binary and its license/distribution terms, enumerate OpenGL calls and all resource consumers, including cloth and other physics visuals.
2. Map each resource path to the exact Vulkan backend and define a bridge (including GPU ownership, synchronization, resize, shutdown, failure handling); prevent direct calls from running without an appropriate context.
3. Implement and test image/buffer transfer and rendering on the actual Windows Intel GPU and the user's NeoForge/Vulkan build, then test Physics Mod features and Sable sublevels in a disposable world.

The exact Physics Mod binary was not provided in this workspace. No safe complete bridge or binary is produced by this investigation. The `sablephysicscompat` jar alone is not the Physics Mod implementation. Keep the user's Vulkan and Physics Mod unchanged; world rendering is unverified.
