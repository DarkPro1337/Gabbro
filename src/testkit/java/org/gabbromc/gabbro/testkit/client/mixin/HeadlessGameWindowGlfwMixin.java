package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.window.GameWindowGLFW;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Defense in depth if a GLFW window object is still initialized. The orchestrator
 * replaces {@code Minecraft.gameWindow} with {@code HeadlessGameWindow} first.
 */
@Mixin(value = GameWindowGLFW.class, remap = false)
abstract class HeadlessGameWindowGlfwMixin {
    @Inject(method = "init(Lnet/minecraft/client/Minecraft;II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipInit(Minecraft minecraft, int width, int height, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
