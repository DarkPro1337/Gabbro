package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.ARBFramebufferObject", remap = false)
abstract class HeadlessARBFramebufferObjectMixin {
    @Inject(method = "glBindFramebuffer(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindFramebuffer_8f2140(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteFramebuffers(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteFramebuffers_c22b3d(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glFramebufferTexture2D(IIIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glFramebufferTexture2D_fb68ab(int a0, int a1, int a2, int a3, int a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGenFramebuffers()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenFramebuffers_c42a02(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

}
