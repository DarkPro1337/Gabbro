package org.gabbromc.gabbro.testkit.client.mixin;

import org.gabbromc.gabbro.testkit.client.headless.HeadlessMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.lwjgl.opengl.GL20", remap = false)
abstract class HeadlessGL20Mixin {
    @Inject(method = "glAttachShader(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glAttachShader_d41526(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glCompileShader(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCompileShader_35597d(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glCreateProgram()I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCreateProgram_48fa7c(CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glCreateShader(I)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glCreateShader_809222(int a0, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glDeleteProgram(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteProgram_a54bad(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDeleteShader(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDeleteShader_946c39(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glDisableVertexAttribArray(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glDisableVertexAttribArray_573f11(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glEnableVertexAttribArray(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glEnableVertexAttribArray_d78bbb(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glGetProgramInfoLog(II)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetProgramInfoLog_46f83e(int a0, int a1, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glGetProgrami(II)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetProgrami_aea62a(int a0, int a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGetShaderInfoLog(II)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetShaderInfoLog_9d6bd1(int a0, int a1, CallbackInfoReturnable<java.lang.String> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue("");
        }
    }

    @Inject(method = "glGetShaderi(II)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetShaderi_3828d0(int a0, int a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glGetUniformLocation(ILjava/lang/CharSequence;)I", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glGetUniformLocation_3b4eac(int a0, java.lang.CharSequence a1, CallbackInfoReturnable<Integer> callback) {
        if (HeadlessMode.enabled()) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = "glLinkProgram(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glLinkProgram_569312(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glShaderSource(ILjava/lang/CharSequence;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glShaderSource_ab6fff(int a0, java.lang.CharSequence a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform1f(IF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform1f_450083(int a0, float a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform1i(II)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform1i_7301b6(int a0, int a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform2f(IFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform2f_f32b8b(int a0, float a1, float a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform2i(III)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform2i_7e7655(int a0, int a1, int a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform3f(IFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform3f_b59987(int a0, float a1, float a2, float a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform3i(IIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform3i_ec21be(int a0, int a1, int a2, int a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform4f(IFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform4f_8065ef(int a0, float a1, float a2, float a3, float a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniform4i(IIIII)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniform4i_00e2f3(int a0, int a1, int a2, int a3, int a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUniformMatrix4fv(IZLjava/nio/FloatBuffer;)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUniformMatrix4fv_1534c9(int a0, boolean a1, java.nio.FloatBuffer a2, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glUseProgram(I)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glUseProgram_f2dab6(int a0, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glVertexAttrib1f(IF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glVertexAttrib1f_10cc72(int a0, float a1, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glVertexAttrib3f(IFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glVertexAttrib3f_0e2366(int a0, float a1, float a2, float a3, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glVertexAttrib4f(IFFFF)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glVertexAttrib4f_248258(int a0, float a1, float a2, float a3, float a4, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

    @Inject(method = "glVertexAttribPointer(IIIZIJ)V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private static void gabbro$glVertexAttribPointer_e6ac9d(int a0, int a1, int a2, boolean a3, int a4, long a5, CallbackInfo callback) {
        if (!HeadlessMode.enabled()) {
            return;
        }
        callback.cancel();
    }

}
