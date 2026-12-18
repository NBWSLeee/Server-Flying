package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Abilities;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerMixin {
    @Shadow @Final private ServerPlayer player;

    @ModifyExpressionValue(method = "handlePlayerPositionChange", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/level/ServerPlayer;noPhysics:Z"))
    private boolean serverflying$allowNoclipPosition(boolean noPhysics) {
        return noPhysics || ServerFlying.isNoclipActive(player);
    }

    @WrapOperation(method = "handlePlayerAbilities", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z", opcode = Opcodes.PUTFIELD))
    private void serverflying$exitNoclipBeforeLanding(Abilities abilities, boolean flying, Operation<Void> original) {
        if (!flying) {
            ServerFlying.beforeLanding(player);
        }
        original.call(abilities, flying);
    }

    @ModifyExpressionValue(method = "handlePlayerPositionChange", at = @At(value = "CONSTANT",
            args = "floatValue=100.0"))
    private float serverflying$flightMovementLimit(float vanillaLimitSquared) {
        return ServerFlying.flightMovementLimitSquared(player, vanillaLimitSquared);
    }
}
