package org.gabbromc.gabbro.testkit.client.mixin;

import java.util.List;
import net.minecraft.client.gui.TooltipElement;
import net.minecraft.client.gui.hud.HudIngame;
import net.minecraft.client.gui.subtitles.SubtitleTracker;
import net.minecraft.client.gui.toasts.GuiElementToastsHud;
import net.minecraft.client.player.controller.PlayerController;
import net.minecraft.client.render.LightmapHelper;
import net.minecraft.client.render.LoadingScreenRenderer;
import net.minecraft.client.render.OpenGLHelper;
import net.minecraft.client.render.ParticleEngine;
import net.minecraft.client.render.RenderGlobal;
import net.minecraft.client.render.TextureManager;
import net.minecraft.client.render.TileEntityRenderDispatcher;
import net.minecraft.client.render.renderer.Shaders;
import net.minecraft.client.net.thread.ThreadDownloadImage;
import net.minecraft.client.render.texture.stitcher.AtlasStitcher;
import net.minecraft.client.render.texture.stitcher.TextureRegistry;
import net.minecraft.client.util.debug.DebugRender;
import net.minecraft.client.util.helper.Colors;
import net.minecraft.core.util.helper.GetMonsterSkinUrlThread;
import net.minecraft.core.util.helper.GetSkinUrlThread;
import net.minecraft.core.world.World;
import net.minecraft.core.world.pos.TilePos;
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

        @Inject(method = "setup()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipSetup(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(method = "update(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipUpdate(float partialTick, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = GetSkinUrlThread.class, remap = false)
    abstract static class SkinUrlMixin {
        @Inject(method = "run()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipSkinLookup(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = GetMonsterSkinUrlThread.class, remap = false)
    abstract static class MonsterSkinUrlMixin {
        @Inject(method = "run()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipMonsterSkinLookup(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = ThreadDownloadImage.class, remap = false)
    abstract static class DownloadImageMixin {
        @Inject(method = "run()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipImageDownload(CallbackInfo callback) {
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

    @Mixin(value = TextureRegistry.class, remap = false)
    abstract static class TextureRegistryMixin {
        @Inject(method = "init()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private static void gabbro$skipInit(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = ParticleEngine.class, remap = false)
    abstract static class ParticleMixin {
        @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(
                method = "crack(Lnet/minecraft/core/world/pos/TilePosc;Lnet/minecraft/core/util/helper/Side;)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private void gabbro$skipCrack(
                net.minecraft.core.world.pos.TilePosc pos,
                net.minecraft.core.util.helper.Side side,
                CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }

        @Inject(
                method = "destroy(Lnet/minecraft/core/world/pos/TilePosc;II)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private void gabbro$skipDestroy(
                net.minecraft.core.world.pos.TilePosc pos, int blockId, int data, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = TileEntityRenderDispatcher.class, remap = false)
    abstract static class TileEntityRenderMixin {
        @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = SubtitleTracker.class, remap = false)
    abstract static class SubtitleMixin {
        @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = HudIngame.class, remap = false)
    abstract static class HudMixin {
        @Inject(method = "updateTick()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipTick(CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = World.class, remap = false)
    abstract static class WorldDisplayMixin {
        @Inject(
                method = "randomDisplayUpdates(Lnet/minecraft/core/world/pos/TilePos;)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private void gabbro$skipDisplay(TilePos pos, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = PlayerController.class, remap = false)
    abstract static class PlayerControllerMixin {
        @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipRender(float partialTick, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = GuiElementToastsHud.class, remap = false)
    abstract static class ToastMixin {
        @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private void gabbro$skipRender(float partialTick, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = DebugRender.class, remap = false)
    abstract static class DebugRenderMixin {
        @Inject(
                method = "render(Lnet/minecraft/client/render/font/FontRenderer;)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private static void gabbro$skipRender(net.minecraft.client.render.font.FontRenderer font, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = OpenGLHelper.class, remap = false)
    abstract static class OpenGLHelperMixin {
        @Inject(method = "checkError(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
        private static void gabbro$skipCheck(String message, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(targets = "org.useless.dragonfly.data.entity.mojang.EntityGeometryMojangData$Cache", remap = false)
    abstract static class EntityGeometryMixin {
        @Inject(
                method = "reload(Lnet/minecraft/client/render/texturepack/TexturePackList;)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private static void gabbro$skipReload(
                net.minecraft.client.render.texturepack.TexturePackList packs, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }

    @Mixin(value = TooltipElement.class, remap = false)
    abstract static class TooltipMixin {
        @Inject(
                method = "reloadStyles(Lnet/minecraft/client/render/texturepack/TexturePackList;)V",
                at = @At("HEAD"),
                cancellable = true,
                require = 1,
                remap = false)
        private static void gabbro$skipReload(
                net.minecraft.client.render.texturepack.TexturePackList packs, CallbackInfo callback) {
            if (HeadlessMode.enabled()) {
                callback.cancel();
            }
        }
    }
}
