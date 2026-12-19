package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.input.Mouse", remap = false)
abstract class HeadlessMouseMixin {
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

    @Inject(method = "setGrabbed(Z)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$grab(boolean grabbed, CallbackInfo callback) {
        cancel(callback);
    }

    @Inject(method = "setCursorPosition(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$cursor(int x, int y, CallbackInfo callback) {
        cancel(callback);
    }

    @Inject(method = "isButtonDown(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$buttonDown(int button, CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "isCreated()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$created(CallbackInfoReturnable<Boolean> callback) {
        set(callback, true);
    }

    @Inject(method = "next()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$next(CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "isGrabbed()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$grabbed(CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
    }

    @Inject(method = "getDX()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$dx(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getDY()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$dy(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getX()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$x(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getEventX()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$eventX(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getEventY()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$eventY(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getY()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$y(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getEventDWheel()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$wheel(CallbackInfoReturnable<Integer> callback) {
        set(callback, 0);
    }

    @Inject(method = "getEventButton()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$button(CallbackInfoReturnable<Integer> callback) {
        set(callback, -1);
    }

    @Inject(method = "getEventButtonState()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$buttonState(CallbackInfoReturnable<Boolean> callback) {
        set(callback, false);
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

    @Inject(method = "getDWheel()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$getDWheel_19581c(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "getPrivilegedBoolean(Ljava/lang/String;)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$getPrivilegedBoolean_f65e9d(java.lang.String a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }
}
