package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(Player.class)
abstract class PlayerMixin {
    @ModifyExpressionValue(method = "causeFallDamage", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/player/Abilities;mayfly:Z"))
    private boolean serverflying$keepFallImmunity(boolean mayFly) {
        return mayFly && (!((Object) this instanceof ServerPlayer player) || !ServerFlying.takesFallDamage(player));
    }

    @ModifyExpressionValue(method = "addAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Abilities;pack()Lnet/minecraft/world/entity/player/Abilities$Packed;"))
    private Abilities.Packed serverflying$saveVanillaAbilities(Abilities.Packed abilities) {
        // The flight attachment is restored after the server checks the player's permissions on login.
        return (Object) this instanceof ServerPlayer player ? ServerFlying.abilitiesForSave(player, abilities) : abilities;
    }
}
