package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.yukinosuki.serverflying.NoclipRenderState;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void serverflying$extractNoclipState(CameraRenderState state, DeltaTracker deltaTracker,
            CallbackInfo callback) {
        Camera camera = (Camera) (Object) this;
        boolean noclip = state.initialized && state.isFirstPerson && camera.entity() instanceof LocalPlayer player
                && ServerFlying.isNoclipActive(player);
        state.setData(NoclipRenderState.NOCLIP, noclip);

        // In solid blocks, the terrain occlusion graph can hide the scene behind the overlay.
        if (noclip && camera.entity().level().getBlockState(state.blockPos).isSolidRender()) {
            state.smartCull = false;
        }
    }
}
