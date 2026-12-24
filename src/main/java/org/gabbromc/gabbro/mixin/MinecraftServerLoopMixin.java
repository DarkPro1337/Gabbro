package org.gabbromc.gabbro.mixin;

import net.minecraft.server.MinecraftServer;
import org.gabbromc.gabbro.ServerObservability;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Measures elapsed {@code Thread.sleep} in {@code MinecraftServer.run()}. Bytecode has three
 * call sites: the main-loop {@code sleep(1)}, and two {@code sleep(10)} recovery loops.
 */
@Mixin(value = MinecraftServer.class, remap = false)
abstract class MinecraftServerLoopMixin {
    @Redirect(
            method = "run()V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"),
            require = 3,
            expect = 3,
            allow = 3,
            remap = false)
    private void gabbro$sleep(long millis) throws InterruptedException {
        long start = System.nanoTime();
        try {
            Thread.sleep(millis);
        } finally {
            ServerObservability.current().onSleep(System.nanoTime() - start);
        }
    }
}
