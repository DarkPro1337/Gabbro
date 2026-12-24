package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.openal.ALC10", remap = false)
abstract class HeadlessALC10Mixin {
    @Inject(method = "alcCloseDevice(J)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcCloseDevice_eb39ae(long a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "alcCreateContext(JLjava/nio/IntBuffer;)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcCreateContext_de9be8(long a0, java.nio.IntBuffer a1, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "alcDestroyContext(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcDestroyContext_e09755(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alcMakeContextCurrent(J)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcMakeContextCurrent_237f8f(long a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "alcOpenDevice(Ljava/lang/CharSequence;)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcOpenDevice_64fda8(java.lang.CharSequence a0, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "alcOpenDevice(Ljava/nio/ByteBuffer;)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alcOpenDevice_f9ac12(java.nio.ByteBuffer a0, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }
}
