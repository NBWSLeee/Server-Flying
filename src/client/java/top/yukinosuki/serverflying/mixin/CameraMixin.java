package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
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
        boolean translucent = state.initialized && camera.entity() instanceof LocalPlayer player
                && (ServerFlying.isTranslucentViewActive(player)
                        || (ServerFlying.isNoclipActive(player) && serverflying$isInsideBlock(player.level(), state.pos)));
        state.setData(NoclipRenderState.TRANSLUCENT_TERRAIN, translucent);

        // Opaque sections must not occlude other sections when the terrain is translucent.
        if (translucent) {
            state.smartCull = false;
        }
    }

    @Unique
    private static boolean serverflying$isInsideBlock(Level level, Vec3 position) {
        BlockPos block = BlockPos.containing(position);
        VoxelShape shape = level.getBlockState(block).getShape(level, block);
        if (shape == Shapes.block()) {
            return true;
        }
        if (shape.isEmpty()) {
            return false;
        }

        double x = position.x - block.getX();
        double y = position.y - block.getY();
        double z = position.z - block.getZ();
        for (AABB box : shape.toAabbs()) {
            if (box.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }
}
