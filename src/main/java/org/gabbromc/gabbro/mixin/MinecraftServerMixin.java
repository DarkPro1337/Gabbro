package org.gabbromc.gabbro.mixin;

import java.util.AbstractList;
import java.util.List;
import net.minecraft.core.net.ServerCommandEntry;
import net.minecraft.server.MinecraftServer;
import org.gabbromc.gabbro.BenchCommands;
import org.gabbromc.gabbro.GabbroBenchmark;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickStats;
import org.gabbromc.gabbro.chunk.LoadedChunkConsistency;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class MinecraftServerMixin {
    private static final int CLAIM_LIMIT = 32;

    @Shadow
    private List<ServerCommandEntry> commands;

    private CommandTexts commandTexts;
    private final String[] claimedCommands = new String[CLAIM_LIMIT];

    /**
     * Claims every queued {@code gabbro-bench} or {@code profile} line before the game command parser runs.
     * Stdin and the dedicated-server GUI are the only producers of this queue, so a connected
     * player cannot arm or reject a window. Handling stays on the server thread, which also
     * owns {@code doTick()} measurement state.
     */
    @Inject(method = "commandLineParser()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$controlledWindow(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        synchronized (commands) {
            if (commands.isEmpty()) {
                return;
            }
            if (commandTexts == null) {
                commandTexts = new CommandTexts(commands);
            }
            while (true) {
                int taken = BenchCommands.drain(commandTexts, claimedCommands);
                for (int index = 0; index < taken; index++) {
                    String command = claimedCommands[index];
                    claimedCommands[index] = null;
                    GabbroServer.LOGGER.info(GabbroBenchmark.handleCommand(command));
                }
                if (taken < claimedCommands.length) {
                    return;
                }
            }
        }
    }

    @Inject(method = "doTick()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        long now = System.nanoTime();
        TickStats.SERVER.begin(now);
        GabbroBenchmark.onBegin(now);
        ServerObservability.current().onTickBegin(now);
    }

    @Inject(method = "doTick()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        long now = System.nanoTime();
        TickStats.SERVER.end(now);
        GabbroBenchmark.onEnd(now);
        ServerObservability.current().onTickEnd(now);
    }

    @Inject(method = "stopServer()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$shutdownBegin(CallbackInfo callback) {
        LoadedChunkConsistency.beforeShutdown((MinecraftServer) (Object) this);
        GabbroServer.onShutdownBegin();
    }

    @Inject(method = "stopServer()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$shutdownComplete(CallbackInfo callback) {
        GabbroServer.onShutdownComplete();
    }

    @Inject(
            method = "initWorld(Lnet/minecraft/core/world/save/ISaveFormat;Ljava/lang/String;J)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterWorldInit(CallbackInfo callback) {
        LoadedChunkConsistency.afterWorlds((MinecraftServer) (Object) this);
    }

    private static final class CommandTexts extends AbstractList<String> {
        private final List<ServerCommandEntry> entries;

        private CommandTexts(List<ServerCommandEntry> entries) {
            this.entries = entries;
        }

        @Override
        public String get(int index) {
            return entries.get(index).command;
        }

        @Override
        public int size() {
            return entries.size();
        }

        @Override
        public String remove(int index) {
            return entries.remove(index).command;
        }
    }
}
