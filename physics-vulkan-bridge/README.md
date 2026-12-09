# Experimental context-lifecycle component

This is **not a Minecraft mod or a working Physics Mod bridge**. `ContextLease` tracks the lifecycle of a hidden GL context with restore-on-failure and same-thread cleanup. `LwjglContextDriver` provides an unintegrated GLFW/LWJGL implementation. It creates no Vulkan resources, performs no GL–Vulkan image/buffer transfer, does not share GL texture IDs with Vulkan, and does not render Physics Mod effects. The Physics Mod still crashes unchanged. Merely wiring this in is unsafe and insufficient.

GLFW creation/destruction must be performed on the platform's GLFW main thread and requires existing GLFW initialization. GLFW hints are global and reset by this prototype. Restoring another thread's context is forbidden. A real integration needs explicit ownership, per-thread current context, a shutdown hook, GPU selection and capabilities checks, all resource transfer/synchronization and rendering, with proper failure handling; this prototype has not been run in Windows or Minecraft. It assumes a core GL 3.2 context, which is not proven sufficient for Physics Mod.

The fake-driver tests check lifecycle state only, not the GPU or actual LWJGL behavior.
