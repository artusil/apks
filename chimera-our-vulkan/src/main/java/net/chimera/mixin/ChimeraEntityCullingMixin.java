// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.chimera.render.shader.ChimeraEntityBridge;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shadow draws use the light frustum, not the host's camera-section visibility cache. */
@Mixin(EntityRenderer.class)
public abstract class ChimeraEntityCullingMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 1)
    private <T extends Entity> void chimera$shadowCasters(T entity, Frustum frustum, double cameraX,
                                                           double cameraY, double cameraZ,
                                                           CallbackInfoReturnable<Boolean> callback) {
        if (!ChimeraEntityBridge.isShadowCasterPass()) return;
        AABB box = entity.getBoundingBoxForCulling().inflate(0.5D);
        callback.setReturnValue(entity.shouldRender(cameraX, cameraY, cameraZ)
                && (entity.noCulling || frustum.isVisible(box)));
    }
}
