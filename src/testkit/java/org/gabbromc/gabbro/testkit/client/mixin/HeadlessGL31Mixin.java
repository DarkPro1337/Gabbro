package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL31", remap = false)
abstract class HeadlessGL31Mixin {
    @Inject(method = "glCopyBufferSubData(IIJJJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCopyBufferSubData_6b023c(int a0, int a1, long a2, long a3, long a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDrawArraysInstanced(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDrawArraysInstanced_b5e078(int a0, int a1, int a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGetUniformBlockIndex(ILjava/lang/CharSequence;)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetUniformBlockIndex_ac321d(int a0, java.lang.CharSequence a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glUniformBlockBinding(III)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniformBlockBinding_8fae79(int a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
