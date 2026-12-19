package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ScaledResolution;
import org.gabbromc.gabbro.testkit.client.TestKitClient;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessGameWindow;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, remap = false)
abstract class HeadlessMinecraftMixin {
    @Shadow
    public net.minecraft.client.render.window.GameWindow gameWindow;

    @Shadow
    public ScaledResolution resolution;

    @Inject(method = "startGame()V", at = @At("HEAD"), require = 1, remap = false)
    private void gabbro$headlessWindow(CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        gameWindow = new HeadlessGameWindow();
        // ScaledResolution keeps the constructor window. Recreate it so GUI math
        // uses the dummy 854x480 size instead of the uninitialized GLFW zeros.
        resolution = new ScaledResolution(gameWindow);
    }

    @Inject(method = "startGame()V", at = @At("RETURN"), require = 1, remap = false)
    private void gabbro$headlessStarted(CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        Minecraft minecraft = (Minecraft) (Object) this;
        String screen = minecraft.currentScreen == null ? "none" : minecraft.currentScreen.getClass().getName();
        TestKitClient.LOGGER.info("GABBRO_TESTKIT_HEADLESS_STARTED screen={}", screen);
        TestKitClient.LOGGER.info(
                "GABBRO_TESTKIT_HEADLESS_WINDOW class={} handle={}",
                gameWindow == null ? "none" : gameWindow.getClass().getName(),
                gameWindow == null ? -1L : gameWindow.getHandle());
    }

    @Redirect(
            method = "startGame()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/net/thread/ThreadDownloadResources;start()V"),
            require = 1,
            remap = false)
    private void gabbro$skipDownloadStart(net.minecraft.client.net.thread.ThreadDownloadResources thread) {
        if (!HeadlessMode.enabled()) {
            thread.start();
        }
    }

    @Inject(method = "loadScreen()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipLoadScreen(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "screenshotListener()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipScreenshot(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
