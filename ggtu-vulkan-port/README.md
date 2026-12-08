# GGTU Vulkan port — work in progress, NOT a Minecraft mod

This directory contains an unintegrated experimental interpolation compute shader and a CPU reference. It is **not a JAR**, does not hook Minecraft or the user's VulkanMod, and cannot generate or present in-game frames. No performance or GPU correctness claims are made.

The shader calculates phase-dependent intermediate pixels from previous/current world images and current-to-previous UV motion, with disocclusion/color disagreement and overlay fallback. Its motion convention follows the GPL-3.0 GGTU source at https://github.com/Lakussik/GGTU, commit 72b3ce54ef10620a6a1756f61168944648b; that source targets newer Fabric, not NeoForgeGGTU 1.2.4. This is an initial independent kernel, not a port of the full GGTU pipeline. It lacks GGTU's depth-based vector reconstruction, entity/hand motion, sophisticated occlusion and UI handling. Camera-only motion will not properly reconstruct independently moving objects.

## Shader contract

All inputs have the output extent; colors must use the same linear color space, and the host must handle any swapchain color-space conversion. Color images use bilinear, clamp-to-edge sampling; the conservative UI mask uses nearest sampling and must include HUD, hand, and other overlays; motion uses nearest sampling. Motion RG is displacement in normalized UV from previous to current, B confidence, A validity. The host must ensure finite values and `0 <= colorRejectLow < colorRejectHigh`, and a nonnegative maxMotion. The output uses rgba8 storage. The host must choose a GPU format supporting sampled/storage use and appropriate format conversion. The pass has no temporal state. Phase i / N for i=1..N-1 provides 1, 3, 7, or 15 synthetic frames for the requested 2x/4x/8x/16x modes; the real current frame is shown last. Fallback pixels are taken from the current complete frame, not claimed as reconstructed pixels.

## Necessary integration work

* Capture both world-only images, full composited current image, depth and camera transforms, and a conservative UI/hand mask at the correct render stages, including shaderpack compatibility. Compute valid depth/camera motion and handle moving entities, occlusion and reset conditions.
* Allocate and synchronize storage/sampled images, descriptor sets, pipelines, and per-phase resources. Handle format, layouts, barriers, resize, device loss, memory lifetime, and concurrent GPU reads/writes.
* Integrate with the exact supplied VulkanMod. Bytecode inspection of `release/vulkanmod-sable-entity-experimental.jar` shows `Renderer.beginFrame` waits for a per-frame fence and acquires one swapchain image, `DefaultMainPass.end` transitions the image for presentation and ends the command buffer, and `Renderer.endFrame` submits once. Extra presentations cannot be obtained merely by changing GGTU multipliers: acquire, submit, present, semaphore/fence ownership, pacing, vsync, swapchain recreation and fallback must be redesigned without breaking the original frame loop.
* Build NeoForge integration/configuration for the exact host and version, runtime-test mixins, run Vulkan validation layers and real game/GPU tests, measure frame pacing and visual artifacts. High multipliers increase latency and GPU load; a higher presentation rate is not guaranteed.

Run the CPU checks: `PYTHONPATH=ggtu-vulkan-port python -m unittest discover -s ggtu-vulkan-port/tests -v`. These validate a toy reference only, not the shader implementation, Vulkan synchronization or gameplay.
