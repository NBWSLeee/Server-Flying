package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerMixin {
    @Shadow @Final private ServerPlayer player;

    @ModifyExpressionValue(method = "handlePlayerPositionChange", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/level/ServerPlayer;noPhysics:Z"))
    private boolean serverflying$allowPhasedPosition(boolean noPhysics) {
        return noPhysics || ServerFlying.isPhasing(player);
    }

    @Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
    private void serverflying$bypassMovementCheck(boolean fallFlying, CallbackInfoReturnable<Boolean> callback) {
        if (ServerFlying.shouldBypassMovementChecks(player)) {
            callback.setReturnValue(false);
        }
    }
}
