# Sable v7: experimental Veil startup workaround

The 14:32 log shows Veil's `PipelineGlStateManagerMixin` cannot wrap `_glGenBuffers`: the exact NeoVulkanMod replaces this method. Inspection shows that mixin is solely four direct-state-access object-creation wrappers (buffers, vertex arrays, framebuffers, renderbuffers); the target Vulkan mixin also replaces those four methods. v7 removes that mixin entry from the embedded Veil config, retaining all other entries and the v6 Sable bridge. This bypasses these Veil wrappers, it does **not** port Veil to Vulkan; features relying on them may fail. The game, GPU, render correctness, and mixin interaction remain untested. v4's earlier bypasses still apply.

The same log also reports Create Flight Control `ToolGunValueSettingsMixin` invalid non-private static method, separately. It is logged as WARN, while Veil is reported as the mod construction failure; impact after the Veil workaround is unknown. There is also a native crash in `lwjgl_opengl.dll` after the mod-loading failure: the log doesn't establish its exact cause, and this workaround does not prove it is fixed. No Flight Control JAR was available for inspection or modification.

Back up worlds and test on a new world. Use v7 *instead of* all other Sable JARs, keep the existing user Vulkan. This is not a full compatibility fix.
