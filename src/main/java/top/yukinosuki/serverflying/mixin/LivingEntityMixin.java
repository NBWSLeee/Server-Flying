package top.yukinosuki.serverflying.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    // noPhysics (see EntityMixin) only skips block/solid-entity collision during movement; it does not
    // stop the soft entity "push" mechanic, so a noclipping player could still shove mobs aside or be
    // shoved by them while phasing through walls. Suppress pushing in both directions while active.
    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
    private void serverflying$skipPushingWhileNoclipping(CallbackInfo callback) {
        if ((Object) this instanceof Player player && ServerFlying.isNoclipActive(player)) {
            callback.cancel();
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void serverflying$notPushableWhileNoclipping(CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof Player player && ServerFlying.isNoclipActive(player)) {
            callback.setReturnValue(false);
        }
    }
}
