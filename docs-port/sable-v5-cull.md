# Sable v5 culling hook — experimental

The 13:59 crash showed `sable$cull` failed to match its injection in `setupRender`. The exact Sable v4 bytecode expects a profiler call with `popPush("update")`. The user's Vulkan mixin replaces `setupRender` with a `WorldRenderer.setupRenderer` call, so the old injection point no longer exists.

The v5 patch retargets only that injection to `setupRender` TAIL; the culling handler and all other class/mixin code are unchanged. The Sable mixin already has priority 1002. The hook now executes after the Vulkan world renderer's setup, not at the original profiler location. This is an experiment: call order and compatibility have not been verified in-game, and other mixin conflicts may remain. Water occlusion and the Veil mixins disabled by v4 remain disabled. Back up worlds and test on a new world. Do not claim full Sable/Vulkan compatibility.

Input v4 SHA-256 `c69b5ab1760ce6fb12a4258909a211c24d9820653c3f731b48965778ee917ee6`. Output SHA-256 `05e2d9df6008f3c14c1d90d7bb88653a37f3516ce7b48d92a775297d1b5b9958`. The patch tool verifies the exact input hash, the old bytecode annotation, every archive entry and ZIP CRCs; it does not run Minecraft or validate graphics.
