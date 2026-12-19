package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.sound.SoundEngine;
import net.minecraft.client.sound.SoundEntry;
import net.minecraft.core.entity.Mob;
import net.minecraft.core.sound.SoundCategory;
import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SoundEngine.class, remap = false)
abstract class HeadlessSoundMixin {
    @Inject(method = "init()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipInit(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "loadLibrary()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipLoadLibrary(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "updateOptions()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipUpdateOptions(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "setMuted(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipMuted(boolean muted, CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "updateListener(Lnet/minecraft/core/entity/Mob;F)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipListener(Mob listener, float partialTick, CallbackInfo callback) {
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

    @Inject(method = "destroy()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipDestroy(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "playTitleScreenMusic()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipTitleMusic(CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSound(Ljava/lang/String;Lnet/minecraft/core/sound/SoundCategory;FF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySound(String name, SoundCategory category, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSound(Lnet/minecraft/client/sound/SoundEntry;Lnet/minecraft/core/sound/SoundCategory;FF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundEntry(SoundEntry entry, SoundCategory category, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundAt(Ljava/lang/String;Lnet/minecraft/core/sound/SoundCategory;FFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundAt(
            String name, SoundCategory category, float x, float y, float z, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundAt(Lnet/minecraft/client/sound/SoundEntry;Lnet/minecraft/core/sound/SoundCategory;FFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundAtEntry(
            SoundEntry entry, SoundCategory category, float x, float y, float z, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundWithID(Ljava/lang/String;Lnet/minecraft/core/sound/SoundCategory;FFLjava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundWithId(
            String name, SoundCategory category, float volume, float pitch, String id, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundWithID(Lnet/minecraft/client/sound/SoundEntry;Lnet/minecraft/core/sound/SoundCategory;FFLjava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundWithIdEntry(
            SoundEntry entry, SoundCategory category, float volume, float pitch, String id, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundWithIdAtPos(Ljava/lang/String;Lnet/minecraft/core/sound/SoundCategory;FFFFFLjava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundWithIdAtPos(
            String name,
            SoundCategory category,
            float x,
            float y,
            float z,
            float volume,
            float pitch,
            String id,
            CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playSoundWithIdAtPos(Lnet/minecraft/client/sound/SoundEntry;Lnet/minecraft/core/sound/SoundCategory;FFFFFLjava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlaySoundWithIdAtPosEntry(
            SoundEntry entry,
            SoundCategory category,
            float x,
            float y,
            float z,
            float volume,
            float pitch,
            String id,
            CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playMusic(Ljava/lang/String;FFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlayMusic(String name, float x, float y, float z, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "playMusic(Lnet/minecraft/client/sound/SoundEntry;FFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPlayMusicEntry(
            SoundEntry entry, float x, float y, float z, float volume, float pitch, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "stopMusic()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipStopMusic(CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "preload(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPreload(String name, CallbackInfo callback) {
        skip(callback);
    }

    @Inject(method = "preload(Lnet/minecraft/client/sound/SoundEntry;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gabbro$skipPreloadEntry(SoundEntry entry, CallbackInfo callback) {
        skip(callback);
    }

    private static void skip(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }
}
