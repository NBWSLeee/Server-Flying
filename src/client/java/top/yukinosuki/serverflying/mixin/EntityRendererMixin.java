package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    // Vanilla lights every rendered entity from the sky/block light of the block it stands in, and a
    // solid block's own interior always has zero light, which is exactly why vanilla spectators clipped
    // into a wall never see this: Player#isInvisible() hides a spectator's own body from being rendered
    // at all. Noclip and Translucent View keep the player in their normal gamemode, so their own body
    // still gets submitted for render once it is embedded in a block, and comes out pitch black. Force
    // full brightness for the local player's own model in that one case, the same way the camera/overlay
    // mixins already special-case "camera embedded in a solid-render block".
    @Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
    private void serverflying$keepOwnBodyLit(Entity entity, float partialTick, CallbackInfoReturnable<Integer> callback) {
        if (!(entity instanceof LocalPlayer player)
                || !(ServerFlying.isNoclipActive(player) || ServerFlying.isTranslucentViewActive(player))) {
            return;
        }
        BlockPos probe = BlockPos.containing(entity.getLightProbePosition(partialTick));
        if (player.level().getBlockState(probe).isSolidRender()) {
            callback.setReturnValue(LightCoordsUtil.FULL_BRIGHT);
        }
    }
}
