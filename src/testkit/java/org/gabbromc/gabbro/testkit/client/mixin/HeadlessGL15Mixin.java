package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL15", remap = false)
abstract class HeadlessGL15Mixin {
    @Inject(method = "glBindBuffer(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBindBuffer_b090d5(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBufferData(IJI)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBufferData_39acd6(int a0, long a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBufferData(ILjava/nio/ByteBuffer;I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBufferData_1aa761(int a0, java.nio.ByteBuffer a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBufferData(I[FI)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBufferData_616b68(int a0, float[] a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glBufferSubData(IJLjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBufferSubData_9e66e4(int a0, long a1, java.nio.ByteBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteBuffers(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteBuffers_1d9600(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGenBuffers()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenBuffers_11a97d(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGenBuffers([I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenBuffers_b57fa8(int[] a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a0 != null) {
            java.util.Arrays.fill(a0, 1);
        }
        callback.cancel();
    }

    @Inject(method = "glMapBuffer(II)Ljava/nio/ByteBuffer;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glMapBuffer_a8774c(int a0, int a1, CallbackInfoReturnable<java.nio.ByteBuffer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(java.nio.ByteBuffer.allocateDirect(65536));
        }
    }

    @Inject(method = "glUnmapBuffer(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUnmapBuffer_31500a(int a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(true);
        }
    }

}
