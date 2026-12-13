package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.client.input.PlayerInput;
import net.minecraft.core.block.Block;
import net.minecraft.core.entity.player.Player;
import net.minecraft.core.world.pos.TilePos;
import org.gabbromc.gabbro.testkit.client.TestKitRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerInput.class, remap = false)
abstract class PlayerInputMixin {
    @Shadow
    public float moveForward;

    @Shadow
    public float moveStrafe;

    @Shadow
    public boolean jump;

    @Shadow
    public boolean sneak;

    private final TilePos gabbro$ahead = new TilePos();

    @Inject(
            method = "tick(Lnet/minecraft/core/entity/player/Player;)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$apply(Player player, CallbackInfo callback) {
        TestKitRuntime.Movement movement = TestKitRuntime.movement();
        if (!movement.active) {
            return;
        }
        moveForward = movement.forward;
        moveStrafe = 0F;
        sneak = false;
        if (movement.forward != 0F) {
            player.yRot = movement.yaw;
            player.yRotO = movement.yaw;
        }
        jump = movement.forward != 0F && stepUp(player);
    }

    private boolean stepUp(Player player) {
        double yaw = Math.toRadians(player.yRot);
        double ahead = 0.55D;
        int x = (int) Math.floor(player.x + (-Math.sin(yaw) * ahead));
        int y = (int) Math.floor(player.y + 0.05D);
        int z = (int) Math.floor(player.z + (Math.cos(yaw) * ahead));
        return solid(player, x, y, z) && !solid(player, x, y + 1, z) && !solid(player, x, y + 2, z);
    }

    private boolean solid(Player player, int x, int y, int z) {
        gabbro$ahead.set(x, y, z);
        Block<?> block = player.world.getBlockType(gabbro$ahead);
        return block != null && block.isCollidable();
    }
}
