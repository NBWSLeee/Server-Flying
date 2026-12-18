package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
    @Shadow
    protected abstract boolean isControlledCamera();

    @ModifyExpressionValue(method = "aiStep", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/player/LocalPlayer;noPhysics:Z"))
    private boolean serverflying$allowFlyingInsideBlocks(boolean noPhysics) {
        return noPhysics || ServerFlying.isNoclipActive((LocalPlayer) (Object) this);
    }

    @Inject(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/AbstractClientPlayer;aiStep()V"))
    private void serverflying$stopFlightWithoutInput(CallbackInfo callback) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (!isControlledCamera() || !ServerFlying.isInstantStopActive(player)) {
            return;
        }

        Vec2 movement = player.input.getMoveVector();
        Input keys = player.input.keyPresses;
        boolean stopHorizontal = movement.x == 0.0f && movement.y == 0.0f;
        boolean stopVertical = keys.jump() == keys.shift();
        if (stopHorizontal || stopVertical) {
            Vec3 velocity = player.getDeltaMovement();
            player.setDeltaMovement(stopHorizontal ? 0.0 : velocity.x,
                    stopVertical ? 0.0 : velocity.y, stopHorizontal ? 0.0 : velocity.z);
        }
    }
}
