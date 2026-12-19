package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.ARBVertexBufferObject", remap = false)
abstract class HeadlessARBVertexBufferObjectMixin {
    @Inject(method = "glBufferDataARB(ILjava/nio/ByteBuffer;I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glBufferDataARB_765d6c(int a0, java.nio.ByteBuffer a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGenBuffersARB(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenBuffersARB_d138c9(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }
}
