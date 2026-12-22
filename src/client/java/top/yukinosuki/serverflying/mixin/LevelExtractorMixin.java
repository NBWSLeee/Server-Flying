package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.yukinosuki.serverflying.NoclipRenderRegion;
import top.yukinosuki.serverflying.NoclipRenderState;
import top.yukinosuki.serverflying.ServerFlying;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
    @Shadow @Final
    private LevelRenderState levelRenderState;

    @Shadow @Final
    private LevelRenderer levelRenderer;

    @Shadow
    private SectionUpdateTracker sectionUpdateTracker;

    @Unique
    private boolean serverflying$previousTranslucency;

    @WrapOperation(method = "extract", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/state/level/LevelRenderState;reset()V"))
    private void serverflying$updateTerrainTranslucency(LevelRenderState state, Operation<Void> reset) {
        // Fabric clears the camera's extra data when the level resets, after the camera was extracted.
        boolean translucent = NoclipRenderState.active(state.cameraRenderState);
        reset.call(state);
        state.cameraRenderState.setData(NoclipRenderState.TRANSLUCENT_TERRAIN, translucent);

        if (serverflying$previousTranslucency == translucent) {
            return;
        }
        serverflying$previousTranslucency = translucent;
        ViewArea viewArea = levelRenderer.viewArea();
        if (viewArea != null && sectionUpdateTracker != null) {
            // Let vanilla replace each mesh after its new buffers have uploaded.
            viewArea.getSections().forEach(section -> {
                var dirtyState = sectionUpdateTracker.getDirtyState(section.getSectionNode());
                if (dirtyState != null) {
                    dirtyState.setDirty(false);
                }
            });
        }
    }

    @ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/chunk/RenderRegionCache;createRegion(Lnet/minecraft/client/multiplayer/ClientLevel;J)Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;"))
    private RenderSectionRegion serverflying$captureTerrainTranslucency(RenderSectionRegion region) {
        if (region != null) {
            ((NoclipRenderRegion) region).serverflying$setTranslucent(NoclipRenderState.active(levelRenderState.cameraRenderState));
        }
        return region;
    }

    // Vanilla only skips the "suffocating in a block" screen overlay for a real LocalPlayer.noPhysics
    // (e.g. true spectator gamemode). Our noclip keeps the player in their normal gamemode, so vanilla
    // would otherwise still plaster the block's own texture across the screen while clipped inside it.
    // Mirror vanilla's own early-out here so noclip gets the same clean pass-through view spectator gets.
    @Inject(method = "getViewBlockingState", at = @At("HEAD"), cancellable = true)
    private static void serverflying$skipViewBlockingOverlay(LocalPlayer player, Frustum frustum,
            CallbackInfoReturnable<BlockState> callback) {
        if (ServerFlying.isNoclipActive(player)) {
            callback.setReturnValue(null);
        }
    }
}
