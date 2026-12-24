package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.SoundRepository;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SoundRepository.class, remap = false)
abstract class HeadlessSoundRepositoryMixin {
    @Inject(
            method = "initialize(Lnet/minecraft/client/Minecraft;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            remap = false)
    private static void gabbro$skipInitialize(Minecraft minecraft, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
