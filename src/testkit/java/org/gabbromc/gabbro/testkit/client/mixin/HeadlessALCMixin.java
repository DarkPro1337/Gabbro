package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.openal.ALC", remap = false)
abstract class HeadlessALCMixin {
    @Inject(method = "createCapabilities(J)Lorg/lwjgl/openal/ALCCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$createCapabilities_462add(long a0, CallbackInfoReturnable<org.lwjgl.openal.ALCCapabilities> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }
}
