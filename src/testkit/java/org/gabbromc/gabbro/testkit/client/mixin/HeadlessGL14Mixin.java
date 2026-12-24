package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL14", remap = false)
abstract class HeadlessGL14Mixin {
    @Inject(method = "glMultiDrawArrays(ILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glMultiDrawArrays_a33b0c(int a0, java.nio.IntBuffer a1, java.nio.IntBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
