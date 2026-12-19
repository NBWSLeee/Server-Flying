package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(ChunkSectionLayer.class)
abstract class ChunkSectionLayerMixin {
    @ModifyReturnValue(method = "pipeline", at = @At("RETURN"))
    private RenderPipeline serverflying$translucentTerrainPipeline(RenderPipeline original) {
        return (Object) this == ChunkSectionLayer.TRANSLUCENT && NoclipRenderState.drawing()
                ? NoclipRenderState.translucentTerrain(original) : original;
    }
}
