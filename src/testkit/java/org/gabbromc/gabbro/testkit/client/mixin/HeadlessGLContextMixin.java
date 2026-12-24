package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GLContext", remap = false)
abstract class HeadlessGLContextMixin {
    @Inject(method = "getCapabilities()Lorg/lwjgl/opengl/ContextCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$getCapabilities_bd7f48(CallbackInfoReturnable<org.lwjgl.opengl.ContextCapabilities> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }
}
