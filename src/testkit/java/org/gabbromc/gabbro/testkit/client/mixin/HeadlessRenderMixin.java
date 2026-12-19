package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.render.WorldRenderer;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldRenderer.class, remap = false)
abstract class HeadlessRenderMixin {
    @Inject(method = "getMouseOver(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipMouseOver(float partialTick, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "updateCameraAndRender(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipCamera(float partialTick, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "updateRenderer()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipRenderer(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
