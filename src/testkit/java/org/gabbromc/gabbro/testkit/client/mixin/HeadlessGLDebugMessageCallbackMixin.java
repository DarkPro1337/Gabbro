package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GLDebugMessageCallback", remap = false)
abstract class HeadlessGLDebugMessageCallbackMixin {
    @Inject(method = "create(Lorg/lwjgl/opengl/GLDebugMessageCallbackI;)Lorg/lwjgl/opengl/GLDebugMessageCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$create_a345f8(org.lwjgl.opengl.GLDebugMessageCallbackI a0, CallbackInfoReturnable<org.lwjgl.opengl.GLDebugMessageCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

}
