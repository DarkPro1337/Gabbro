package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL32", remap = false)
abstract class HeadlessGL32Mixin {
    @Inject(method = "glClientWaitSync(JIJ)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glClientWaitSync_1b7698(long a0, int a1, long a2, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(37146);
        }
    }

    @Inject(method = "glDeleteSync(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteSync_a6fa6f(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glFenceSync(II)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glFenceSync_893fcc(int a0, int a1, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "glTexImage2DMultisample(IIIIIZ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexImage2DMultisample_e355f3(int a0, int a1, int a2, int a3, int a4, boolean a5, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
