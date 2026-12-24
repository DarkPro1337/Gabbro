package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.ARBOcclusionQuery", remap = false)
abstract class HeadlessARBOcclusionQueryMixin {
    @Inject(method = "glGenQueriesARB(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGenQueriesARB_67dc38(java.nio.IntBuffer a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }
}
