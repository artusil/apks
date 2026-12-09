# Experimental Sable Vulkan layer bridge

This is an **untested experiment**, not a completed Vulkan renderer. Sable v5's layer callback expects a local ShaderInstance that Vulkan's replacement `renderSectionLayer` does not have. The patch removes only that callback's injection and wraps the original handler with a TAIL injection. It sets the RenderType state, obtains its shader, initializes and applies it, calls the existing Sable renderer, and clears the state. It preserves Sable's pose and culling code. It depends on NeoVulkanMod's VertexBuffer and Uniform mixins to translate draws and uniform uploads; whether this is sufficient for every pipeline, render layer, or geometry is unknown.

Known risks: shader may be absent, incompatible vertex format, different render pass or pipeline, double rendering or incorrect translucent ordering, incorrect water occlusion, missing chunks/entities and new mixin failures. No Minecraft/GPU test has been run. Exceptions in this experimental callback may leave render state uncleared; they can abort the frame. v4's disabled water/Veil hooks remain disabled. Back up worlds and test only in a new world. Do not install alongside other Sable jars. The original Vulkan experimental jar remains required.

Build: `python3 sable-vulkan-adapter/build.py` with JDK 21. It validates the exact v5 SHA, patches one class and checks every other ZIP entry.
