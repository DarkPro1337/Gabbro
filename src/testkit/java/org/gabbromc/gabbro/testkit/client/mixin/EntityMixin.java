package org.gabbromc.gabbro.testkit.client.mixin;

import net.minecraft.core.entity.Entity;
import net.minecraft.core.entity.player.Player;
import org.gabbromc.gabbro.testkit.client.TestKitRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the one steering yaw when movement is integrated. {@code yRotO} is left
 * alone so the client can interpolate the turn. Input sampling does not write yaw.
 */
@Mixin(value = Entity.class, remap = false)
abstract class EntityMixin {
    @Shadow
    public float yRot;

    @Inject(
            method = "moveRelative(FFF)V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$face(float strafe, float forward, float speed, CallbackInfo callback) {
        TestKitRuntime.Movement movement = TestKitRuntime.movement();
        if (!movement.active || !((Object) this instanceof Player)) {
            return;
        }
        yRot = movement.yaw;
    }

    @ModifyVariable(
            method = "moveRelative(FFF)V",
            at = @At("HEAD"),
            argsOnly = true,
            index = 2,
            require = 1,
            remap = false)
    private float gabbro$forward(float forward) {
        TestKitRuntime.Movement movement = TestKitRuntime.movement();
        if (!movement.active || !((Object) this instanceof Player)) {
            return forward;
        }
        return movement.forward;
    }
}
