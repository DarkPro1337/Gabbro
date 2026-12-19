package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputHandler;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = InputHandler.class, remap = false)
abstract class HeadlessInputHandlerMixin {
    @Inject(
            method = "init(Lnet/minecraft/client/Minecraft;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            remap = false)
    private static void gabbro$skipInit(Minecraft minecraft, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "poll()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$skipPoll(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
