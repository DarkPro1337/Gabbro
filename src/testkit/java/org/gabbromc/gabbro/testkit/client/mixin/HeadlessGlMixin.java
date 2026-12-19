package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL", remap = false)
abstract class HeadlessGlMixin {
    @Inject(method = "createCapabilities()Lorg/lwjgl/opengl/GLCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$createCapabilities(CallbackInfoReturnable<Object> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "createCapabilities(Z)Lorg/lwjgl/opengl/GLCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$createCapabilitiesForward(boolean compatible, CallbackInfoReturnable<Object> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "getCapabilities()Lorg/lwjgl/opengl/GLCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$getCapabilities(CallbackInfoReturnable<Object> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }
}
