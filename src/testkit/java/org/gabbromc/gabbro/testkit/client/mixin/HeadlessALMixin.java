package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.openal.AL", remap = false)
abstract class HeadlessALMixin {
    @Inject(method = "createCapabilities(Lorg/lwjgl/openal/ALCCapabilities;)Lorg/lwjgl/openal/ALCapabilities;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$createCapabilities_6ecafb(org.lwjgl.openal.ALCCapabilities a0, CallbackInfoReturnable<org.lwjgl.openal.ALCapabilities> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "destroy()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$destroy_4262a8(CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }
}
