package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.input.MouseInput;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MouseInput.class, remap = false)
abstract class HeadlessMouseInputMixin {
    @Inject(method = "setRawInput(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipRawInput(boolean enabled, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
