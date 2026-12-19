package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.input.Keyboard", remap = false)
abstract class HeadlessKeyboardMixin {
    @Inject(method = "create()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$create(CallbackInfo callback) {
        cancel(callback);
    }

    @Inject(method = "destroy()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$destroy(CallbackInfo callback) {
        cancel(callback);
    }

    @Inject(method = "poll()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$poll(CallbackInfo callback) {
        cancel(callback);
    }

    @Inject(method = "isCreated()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$created(CallbackInfoReturnable<Boolean> callback) {
        set(callback, true);
    }

    @Inject(method = "next()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$next(CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "isKeyDown(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$keyDown(int key, CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "getEventKey()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$eventKey(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getEventKeyState()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$eventKeyState(CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "getEventCharacter()C", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$eventCharacter(CallbackInfoReturnable<Character> callback) {
        set(callback, Character.valueOf('\0'));
    }

    private static void cancel(CallbackInfo callback) {
        if (HeadlessMode.enabled()) {
            callback.cancel();
        }
    }

    private static <T> void set(CallbackInfoReturnable<T> callback, T value) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(value);
        }
    }

    @Inject(method = "areRepeatEventsEnabled()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$areRepeatEventsEnabled_96fde2(CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "enableRepeatEvents(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$enableRepeatEvents_8e09bc(boolean a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "getKeyName(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$getKeyName_d86593(int a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }
}
