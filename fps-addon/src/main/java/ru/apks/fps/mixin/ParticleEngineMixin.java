package ru.apks.fps.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Limit bursts, not the total number of live particles. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Unique private int fpsguard$createdThisTick;
    @Unique private static final int FPSGUARD_LIMIT = 256;

    @Inject(method = "tick", at = @At("HEAD"))
    private void fpsguard$reset(CallbackInfo ci) {
        fpsguard$createdThisTick = 0;
    }

    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"), cancellable = true)
    private void fpsguard$limit(Particle particle, CallbackInfo ci) {
        if (fpsguard$createdThisTick >= FPSGUARD_LIMIT) ci.cancel();
        else fpsguard$createdThisTick++;
    }
}
