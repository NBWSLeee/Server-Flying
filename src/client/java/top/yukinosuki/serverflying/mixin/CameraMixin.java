package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.yukinosuki.serverflying.NoclipRenderState;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void serverflying$extractTranslucentTerrain(CameraRenderState state, DeltaTracker deltaTracker,
            CallbackInfo callback) {
        Camera camera = (Camera) (Object) this;
        boolean isLocalPlayer = state.initialized && camera.entity() instanceof LocalPlayer;
        LocalPlayer player = isLocalPlayer ? (LocalPlayer) camera.entity() : null;

        // Translucent View always renders terrain at reduced opacity.
        boolean translucent = player != null && ServerFlying.isTranslucentViewActive(player);
        // Plain noclip keeps terrain fully opaque. Vanilla itself only drops occlusion culling for a
        // spectator whose camera sits inside a solid-rendering block (see Camera#extractRenderState),
        // which is exactly what lets a spectator see straight through the wall they are clipped into
        // instead of a black void. Mirror that condition and that fix here for noclip.
        boolean insideSolidBlock = player != null && ServerFlying.isNoclipActive(player)
                && serverflying$isInsideSolidRenderBlock(player.level(), state.pos);
        state.setData(NoclipRenderState.TRANSLUCENT_TERRAIN, translucent);

        // Opaque sections must not occlude other sections when the terrain is translucent, and the same
        // occlusion culling must be dropped for noclip while the camera is embedded in a solid block.
        if (translucent || insideSolidBlock) {
            state.smartCull = false;
        }
    }

    @Unique
    private static boolean serverflying$isInsideSolidRenderBlock(Level level, Vec3 position) {
        BlockPos block = BlockPos.containing(position);
        BlockState blockState = level.getBlockState(block);
        return blockState.isSolidRender();
    }
}
