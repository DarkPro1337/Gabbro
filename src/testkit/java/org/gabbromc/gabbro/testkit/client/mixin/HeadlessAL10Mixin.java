package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.openal.AL10", remap = false)
abstract class HeadlessAL10Mixin {
    @Inject(method = "alBufferData(IILjava/nio/ByteBuffer;I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alBufferData_371447(int a0, int a1, java.nio.ByteBuffer a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alDeleteBuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alDeleteBuffers_7d38d5(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alDeleteSources(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alDeleteSources_0abf7f(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alGenBuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alGenBuffers_d3399c(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alGenSources(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alGenSources_3d74c7(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alGetError()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alGetError_f50c74(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "alGetSourcei(II)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alGetSourcei_523cec(int a0, int a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "alListenerf(IF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alListenerf_c12034(int a0, float a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alListenerfv(ILjava/nio/FloatBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alListenerfv_abc40a(int a0, java.nio.FloatBuffer a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourcePause(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourcePause_ec487b(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourcePlay(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourcePlay_d89d5a(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourceQueueBuffers(ILjava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourceQueueBuffers_dfe54e(int a0, java.nio.IntBuffer a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourceRewind(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourceRewind_7504c5(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourceStop(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourceStop_80ab92(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourceStopv(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourceStopv_a59f92(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourceUnqueueBuffers(ILjava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourceUnqueueBuffers_048c89(int a0, java.nio.IntBuffer a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourcef(IIF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourcef_8a69f6(int a0, int a1, float a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourcefv(IILjava/nio/FloatBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourcefv_718fec(int a0, int a1, java.nio.FloatBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "alSourcei(III)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$alSourcei_9caaf4(int a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }
}
