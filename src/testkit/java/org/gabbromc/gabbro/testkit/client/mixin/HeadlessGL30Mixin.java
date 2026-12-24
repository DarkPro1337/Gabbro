package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL30", remap = false)
abstract class HeadlessGL30Mixin {
    @Inject(method = "glBindBufferRange(IIIJJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindBufferRange_fd27a4(int a0, int a1, int a2, long a3, long a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBindFramebuffer(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindFramebuffer_8f2140(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBindRenderbuffer(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindRenderbuffer_d96809(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBindVertexArray(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindVertexArray_1c43cd(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBlitFramebuffer(IIIIIIIIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBlitFramebuffer_917c9d(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, int a9, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glCheckFramebufferStatus(I)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCheckFramebufferStatus_7e699a(int a0, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(36053);
        }
    }

    @Inject(method = "glDeleteFramebuffers(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteFramebuffers_c22b3d(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteRenderbuffers(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteRenderbuffers_cce8de(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteVertexArrays(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteVertexArrays_136002(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glFramebufferRenderbuffer(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glFramebufferRenderbuffer_b6193c(int a0, int a1, int a2, int a3, CallbackInfo callback) {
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

    @Inject(method = "glGenRenderbuffers()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenRenderbuffers_b028bb(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGenVertexArrays()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenVertexArrays_67bb69(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGenVertexArrays([I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenVertexArrays_52c731(int[] a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a0 != null) {
            java.util.Arrays.fill(a0, 1);
        }
        callback.cancel();
    }

    @Inject(method = "glRenderbufferStorage(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glRenderbufferStorage_3711b7(int a0, int a1, int a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glRenderbufferStorageMultisample(IIIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glRenderbufferStorageMultisample_a4977a(int a0, int a1, int a2, int a3, int a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
