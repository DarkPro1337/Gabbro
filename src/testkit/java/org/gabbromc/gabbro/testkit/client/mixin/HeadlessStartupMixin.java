package org.gabbromc.gabbro.testkit.client.mixin;

import java.util.List;
import net.minecraft.client.render.LightmapHelper;
import net.minecraft.client.render.LoadingScreenRenderer;
import net.minecraft.client.render.RenderGlobal;
import net.minecraft.client.render.TextureManager;
import net.minecraft.client.render.renderer.Shaders;
import net.minecraft.client.render.texture.stitcher.AtlasStitcher;
import net.minecraft.client.util.helper.Colors;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips graphical startup and per-tick texture work that would otherwise build
 * GPU buffers even after OpenGL calls are stubbed.
 */
final class HeadlessStartupMixin {
    private HeadlessStartupMixin() {
    }

    @Mixin(value = Shaders.class, remap = false)
    abstract static class ShadersMixin {
        @Inject(method = "init()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private static void gabbro$skipShaders(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = TextureManager.class, remap = false)
    abstract static class TextureManagerMixin {
        @Inject(method = "refreshTextures(Ljava/util/List;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipRefresh(List<?> errors, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                Colors.loadColors();
                callback.cancel();
            }
        }

        @Inject(method = "updateDynamicTextures(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipDynamic(boolean fonts, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = AtlasStitcher.class, remap = false)
    abstract static class AtlasMixin {
        @Inject(method = "bind()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipBind(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(method = "bind(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipBindIcon(String icon, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = LightmapHelper.class, remap = false)
    abstract static class LightmapMixin {
        @Inject(method = "setLightmapTextureData([I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipLightmap(int[] data, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(method = "enableLightmapRendering()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipEnable(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(method = "disableLightmapRendering()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipDisable(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = LoadingScreenRenderer.class, remap = false)
    abstract static class LoadingScreenMixin {
        @Inject(method = "progressStagePercentage(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipLoadingDraw(int percentage, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = RenderGlobal.class, remap = false)
    abstract static class RenderGlobalMixin {
        @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }
}
