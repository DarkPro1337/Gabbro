package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.net.thread.ThreadDownloadResources;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ThreadDownloadResources.class, remap = false)
abstract class HeadlessDownloadMixin {
    @Inject(method = "run()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipDownload(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
