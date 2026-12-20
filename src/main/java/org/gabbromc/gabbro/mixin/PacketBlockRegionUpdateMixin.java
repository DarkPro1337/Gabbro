package org.gabbromc.gabbro.mixin;

import net.minecraft.core.net.packet.PacketBlockRegionUpdate;
import net.minecraft.core.world.World;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The seven-argument constructor builds the chunk payload and runs {@code Deflater} on the
 * calling thread. {@code PlayerServer.tickSendChunks()} is the verified dedicated-server caller.
 * Packet write on {@code NetworkManager}'s write thread is not this constructor.
 */
@Mixin(value = PacketBlockRegionUpdate.class, remap = false)
abstract class PacketBlockRegionUpdateMixin {
    @Inject(
            method = "<init>(IIIIIILnet/minecraft/core/world/World;)V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeCompress(
            int x, int y, int z, int xSize, int ySize, int zSize, World world, CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().beginPhase(TickPhase.COMPRESS_PACKET, System.nanoTime());
    }

    @Inject(
            method = "<init>(IIIIIILnet/minecraft/core/world/World;)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterCompress(
            int x, int y, int z, int xSize, int ySize, int zSize, World world, CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().endPhase(TickPhase.COMPRESS_PACKET, System.nanoTime());
    }
}
