package ru.apks.vulkanrust.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.apks.vulkanrust.NativeBlur;

@Pseudo
@Mixin(targets = "net.vulkanmod.render.chunk.build.color.BoxBlur", remap = false)
public abstract class BoxBlurMixin {
    @Inject(method = "blur([I[III)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void vulkanrust$blur(int[] buffer, int[] temp, int width, int radius, CallbackInfo ci) {
        if (NativeBlur.tryBlur(buffer, temp, width, radius)) ci.cancel();
    }
}
