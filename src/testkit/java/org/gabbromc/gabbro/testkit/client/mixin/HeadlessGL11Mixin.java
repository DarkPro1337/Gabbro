package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL11", remap = false)
abstract class HeadlessGL11Mixin {
    @Inject(method = "glBindTexture(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindTexture_2296cb(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBlendFunc(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBlendFunc_017570(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glClear(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glClear_148bd6(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glClearColor(FFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glClearColor_0053b5(float a0, float a1, float a2, float a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glClearDepth(D)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glClearDepth_84359e(double a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glColorMask(ZZZZ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glColorMask_31ec25(boolean a0, boolean a1, boolean a2, boolean a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glCullFace(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCullFace_e8fc81(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteTextures(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteTextures_c7afad(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteTextures(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteTextures_74f240(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDepthFunc(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDepthFunc_97d836(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDepthMask(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDepthMask_b339da(boolean a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDisable(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDisable_69a1c0(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDrawArrays(III)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDrawArrays_76d8e8(int a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glEnable(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glEnable_a28ba5(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glFrontFace(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glFrontFace_4ee177(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGenTextures()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenTextures_b5752c(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGetError()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetError_46c5f2(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "glGetInteger(I)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetInteger_a3fda9(int a0, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "glGetIntegerv(ILjava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetIntegerv_bb2775(int a0, java.nio.IntBuffer a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGetString(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetString_7c0675(int a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("Gabbro Headless");
        }
    }

    @Inject(method = "glGetTexImage(IIIILjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetTexImage_13c839(int a0, int a1, int a2, int a3, java.nio.ByteBuffer a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGetTexLevelParameteri(III)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetTexLevelParameteri_0279db(int a0, int a1, int a2, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "glGetTexParameteri(II)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetTexParameteri_7cc4fb(int a0, int a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "glIsEnabled(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glIsEnabled_ab9415(int a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glPixelStorei(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glPixelStorei_dd737b(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glPolygonOffset(FF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glPolygonOffset_631ea4(float a0, float a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glReadPixels(IIIIIIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glReadPixels_628e59(int a0, int a1, int a2, int a3, int a4, int a5, long a6, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glScissor(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glScissor_e8648a(int a0, int a1, int a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexImage2D(IIIIIIIIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexImage2D_635cec(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, long a8, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexImage2D(IIIIIIIILjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexImage2D_ca14ec(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, java.nio.ByteBuffer a8, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexParameterf(IIF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexParameterf_9e2da1(int a0, int a1, float a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexParameterfv(II[F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexParameterfv_f287a9(int a0, int a1, float[] a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexParameteri(III)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexParameteri_5ae777(int a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexParameteriv(II[I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexParameteriv_175faf(int a0, int a1, int[] a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexSubImage2D(IIIIIIIILjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexSubImage2D_4233d7(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, java.nio.ByteBuffer a8, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glViewport(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glViewport_0aee99(int a0, int a1, int a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }


    @Inject(method = "glCallLists(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCallLists_5bbc61(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glColorPointer(IIIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glColorPointer_cd0828(int a0, int a1, int a2, long a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGenTextures(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenTextures_e860cb(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a0 != null) {
            for (int index = 0; index < a0.remaining(); index++) {
                a0.put(a0.position() + index, 1);
            }
        }
        callback.cancel();
    }

    @Inject(method = "glLineWidth(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glLineWidth_07e413(float a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glNormalPointer(IIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glNormalPointer_9fdd30(int a0, int a1, long a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glReadPixels(IIIIIILjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glReadPixels_fd2e6d(int a0, int a1, int a2, int a3, int a4, int a5, java.nio.ByteBuffer a6, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glTexCoordPointer(IIIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glTexCoordPointer_af7a8d(int a0, int a1, int a2, long a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glVertexPointer(IIIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glVertexPointer_704a05(int a0, int a1, int a2, long a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }
}
