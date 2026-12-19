package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.render.shader.ShadersRenderer;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShadersRenderer.class, remap = false)
abstract class HeadlessRendererMixin {
    @Inject(method = "beginRenderGame(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$begin(float partialTick, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "endRenderGame(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$end(float partialTick, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
