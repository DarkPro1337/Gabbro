package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.glfw.GLFW", remap = false)
abstract class HeadlessGlfwMixin {
    @Inject(method = "glfwCreateStandardCursor(I)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwCreateStandardCursor_55714(int a0, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "glfwCreateWindow(IILjava/lang/CharSequence;JJ)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwCreateWindow_61230(int a0, int a1, java.lang.CharSequence a2, long a3, long a4, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "glfwDestroyWindow(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwDestroyWindow_67512(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwGetClipboardString(J)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetClipboardString_2082(long a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glfwGetError(Lorg/lwjgl/PointerBuffer;)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetError_79619(org.lwjgl.PointerBuffer a0, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0);
        }
    }

    @Inject(method = "glfwGetFramebufferSize(JLjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetFramebufferSize_5598(long a0, java.nio.IntBuffer a1, java.nio.IntBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a1 != null) { a1.put(0, HeadlessMode.WIDTH); }
        if (a2 != null) { a2.put(0, HeadlessMode.HEIGHT); }
        callback.cancel();
    }

    @Inject(method = "glfwGetGamepadName(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetGamepadName_93862(int a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glfwGetGamepadState(ILorg/lwjgl/glfw/GLFWGamepadState;)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetGamepadState_38311(int a0, org.lwjgl.glfw.GLFWGamepadState a1, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glfwGetJoystickGUID(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetJoystickGUID_93862(int a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glfwGetJoystickName(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetJoystickName_93862(int a0, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glfwGetMonitorPos(JLjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetMonitorPos_5598(long a0, java.nio.IntBuffer a1, java.nio.IntBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a1 != null) { a1.put(0, 0); }
        if (a2 != null) { a2.put(0, 0); }
        callback.cancel();
    }

    @Inject(method = "glfwGetMonitors()Lorg/lwjgl/PointerBuffer;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetMonitors_29422(CallbackInfoReturnable<org.lwjgl.PointerBuffer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwGetPrimaryMonitor()J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetPrimaryMonitor_32220(CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1L);
        }
    }

    @Inject(method = "glfwGetVideoMode(J)Lorg/lwjgl/glfw/GLFWVidMode;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetVideoMode_75992(long a0, CallbackInfoReturnable<org.lwjgl.glfw.GLFWVidMode> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwGetWindowMonitor(J)J", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetWindowMonitor_21043(long a0, CallbackInfoReturnable<Long> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(0L);
        }
    }

    @Inject(method = "glfwGetWindowPos(JLjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetWindowPos_5598(long a0, java.nio.IntBuffer a1, java.nio.IntBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a1 != null) { a1.put(0, 0); }
        if (a2 != null) { a2.put(0, 0); }
        callback.cancel();
    }

    @Inject(method = "glfwGetWindowSize(JLjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwGetWindowSize_5598(long a0, java.nio.IntBuffer a1, java.nio.IntBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        if (a1 != null) { a1.put(0, HeadlessMode.WIDTH); }
        if (a2 != null) { a2.put(0, HeadlessMode.HEIGHT); }
        callback.cancel();
    }

    @Inject(method = "glfwHideWindow(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwHideWindow_67512(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwInit()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwInit_88412(CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "glfwJoystickIsGamepad(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwJoystickIsGamepad_38206(int a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glfwJoystickPresent(I)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwJoystickPresent_38206(int a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glfwMakeContextCurrent(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwMakeContextCurrent_67512(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwPollEvents()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwPollEvents_9824(CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwRawMouseMotionSupported()Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwRawMouseMotionSupported_88412(CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glfwSetCharCallback(JLorg/lwjgl/glfw/GLFWCharCallbackI;)Lorg/lwjgl/glfw/GLFWCharCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetCharCallback_99715(long a0, org.lwjgl.glfw.GLFWCharCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWCharCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetClipboardString(JLjava/lang/CharSequence;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetClipboardString_51594(long a0, java.lang.CharSequence a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetCursor(JJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetCursor_96989(long a0, long a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetCursorEnterCallback(JLorg/lwjgl/glfw/GLFWCursorEnterCallbackI;)Lorg/lwjgl/glfw/GLFWCursorEnterCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetCursorEnterCallback_8207(long a0, org.lwjgl.glfw.GLFWCursorEnterCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWCursorEnterCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetCursorPos(JDD)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetCursorPos_67620(long a0, double a1, double a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetCursorPosCallback(JLorg/lwjgl/glfw/GLFWCursorPosCallbackI;)Lorg/lwjgl/glfw/GLFWCursorPosCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetCursorPosCallback_72404(long a0, org.lwjgl.glfw.GLFWCursorPosCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWCursorPosCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetFramebufferSizeCallback(JLorg/lwjgl/glfw/GLFWFramebufferSizeCallbackI;)Lorg/lwjgl/glfw/GLFWFramebufferSizeCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetFramebufferSizeCallback_50471(long a0, org.lwjgl.glfw.GLFWFramebufferSizeCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWFramebufferSizeCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetInputMode(JII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetInputMode_3545(long a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetKeyCallback(JLorg/lwjgl/glfw/GLFWKeyCallbackI;)Lorg/lwjgl/glfw/GLFWKeyCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetKeyCallback_41036(long a0, org.lwjgl.glfw.GLFWKeyCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWKeyCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetMouseButtonCallback(JLorg/lwjgl/glfw/GLFWMouseButtonCallbackI;)Lorg/lwjgl/glfw/GLFWMouseButtonCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetMouseButtonCallback_30961(long a0, org.lwjgl.glfw.GLFWMouseButtonCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWMouseButtonCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetScrollCallback(JLorg/lwjgl/glfw/GLFWScrollCallbackI;)Lorg/lwjgl/glfw/GLFWScrollCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetScrollCallback_11674(long a0, org.lwjgl.glfw.GLFWScrollCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWScrollCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetWindowAttrib(JII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowAttrib_3545(long a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetWindowFocusCallback(JLorg/lwjgl/glfw/GLFWWindowFocusCallbackI;)Lorg/lwjgl/glfw/GLFWWindowFocusCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowFocusCallback_84016(long a0, org.lwjgl.glfw.GLFWWindowFocusCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWWindowFocusCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwSetWindowIcon(JLorg/lwjgl/glfw/GLFWImage$Buffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowIcon_72928(long a0, org.lwjgl.glfw.GLFWImage.Buffer a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetWindowMonitor(JJIIIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowMonitor_18358(long a0, long a1, int a2, int a3, int a4, int a5, int a6, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetWindowPos(JII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowPos_3545(long a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetWindowSize(JII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowSize_3545(long a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSetWindowSizeCallback(JLorg/lwjgl/glfw/GLFWWindowSizeCallbackI;)Lorg/lwjgl/glfw/GLFWWindowSizeCallback;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSetWindowSizeCallback_20527(long a0, org.lwjgl.glfw.GLFWWindowSizeCallbackI a1, CallbackInfoReturnable<org.lwjgl.glfw.GLFWWindowSizeCallback> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "glfwShowWindow(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwShowWindow_67512(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSwapBuffers(J)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSwapBuffers_67512(long a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwSwapInterval(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwSwapInterval_29904(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwTerminate()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwTerminate_9824(CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwUpdateGamepadMappings(Ljava/nio/ByteBuffer;)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwUpdateGamepadMappings_80645(java.nio.ByteBuffer a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "glfwWindowHint(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwWindowHint_27943(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glfwWindowShouldClose(J)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glfwWindowShouldClose_24400(long a0, CallbackInfoReturnable<Boolean> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(false);
        }
    }

}
