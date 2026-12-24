package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.player.controller.PlayerController;
import org.gabbromc.gabbro.testkit.client.TestKitRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla stops a break when the attack key is up. TestKit preparation digs
 * call the same destroy methods without holding that key, so the stop would
 * clear progress every tick and a solid embedded block would never break.
 */
@Mixin(value = PlayerController.class, remap = false)
abstract class PlayerControllerMixin {
    @Inject(
            method = "stopDestroyBlock()V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$keepPreparationDig(CallbackInfo callback) {
        if (TestKitRuntime.holdingDig()) {
            callback.cancel();
        }
    }
}
