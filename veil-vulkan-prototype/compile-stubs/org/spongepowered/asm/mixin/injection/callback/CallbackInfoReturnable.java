package org.spongepowered.asm.mixin.injection.callback;

/** Compile-only declaration of Mixin's CallbackInfoReturnable. Not shipped. */
public class CallbackInfoReturnable<R> extends CallbackInfo {
    public void setReturnValue(R value) {}
    public R getReturnValue() { return null; }
}
