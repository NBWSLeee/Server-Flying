package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin {
    @Shadow @Final protected ServerPlayer player;

    @Inject(method = "changeGameModeForPlayer", at = @At("HEAD"))
    private void serverflying$rememberFlight(GameType mode, CallbackInfoReturnable<Boolean> callback,
            @Share("wasFlying") LocalBooleanRef wasFlying) {
        wasFlying.set(player.getAbilities().flying);
    }

    @Inject(method = "changeGameModeForPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;onUpdateAbilities()V"))
    private void serverflying$restoreFlight(GameType mode, CallbackInfoReturnable<Boolean> callback,
            @Share("wasFlying") LocalBooleanRef wasFlying) {
        ServerFlying.afterGameModeChange(player, wasFlying.get());
    }
}
