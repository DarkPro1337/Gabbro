package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.Minecraft;
import org.gabbromc.gabbro.testkit.client.TestKitRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, remap = false)
abstract class MinecraftMixin {
    @Inject(method = "startGame()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$connect(CallbackInfo callback) {
        TestKitRuntime.connect((Minecraft) (Object) this);
    }

    @Inject(method = "startGame()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$options(CallbackInfo callback) {
        TestKitRuntime.applyOptions();
    }

    @Inject(method = "runTick()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$tick(CallbackInfo callback) {
        TestKitRuntime.onTick((Minecraft) (Object) this);
    }
}
