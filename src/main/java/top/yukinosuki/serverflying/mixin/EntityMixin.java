package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(Entity.class)
abstract class EntityMixin {
    @ModifyExpressionValue(method = {"move", "isInWall"}, at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/Entity;noPhysics:Z"))
    private boolean serverflying$allowNoclipMovement(boolean noPhysics) {
        return noPhysics || ((Object) this instanceof Player player && ServerFlying.isNoclipActive(player));
    }
}
