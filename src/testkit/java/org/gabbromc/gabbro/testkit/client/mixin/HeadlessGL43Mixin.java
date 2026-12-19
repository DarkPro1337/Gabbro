package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL43", remap = false)
abstract class HeadlessGL43Mixin {
    @Inject(method = "glDebugMessageCallback(Lorg/lwjgl/opengl/GLDebugMessageCallbackI;J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDebugMessageCallback_f5abad(org.lwjgl.opengl.GLDebugMessageCallbackI a0, long a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
