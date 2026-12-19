package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import top.yukinosuki.serverflying.NoclipRenderRegion;

@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
    // Each worker reads the mode captured for its section build, even if the camera has moved since then.
    @Unique
    private static final ThreadLocal<ChunkSectionLayer> SERVER_FLYING_LAYER_OVERRIDE = new ThreadLocal<>();

    @WrapMethod(method = "compile")
    private SectionCompiler.Results serverflying$compileTerrain(SectionPos position, RenderSectionRegion region,
            VertexSorting sorting, SectionBufferBuilderPack buffers, Operation<SectionCompiler.Results> original) {
        ChunkSectionLayer previous = SERVER_FLYING_LAYER_OVERRIDE.get();
        SERVER_FLYING_LAYER_OVERRIDE.set(((NoclipRenderRegion) region).serverflying$isTranslucent()
                ? ChunkSectionLayer.TRANSLUCENT : null);
        try {
            return original.call(position, region, sorting, buffers);
        } finally {
            if (previous == null) {
                SERVER_FLYING_LAYER_OVERRIDE.remove();
            } else {
                SERVER_FLYING_LAYER_OVERRIDE.set(previous);
            }
        }
    }

    @ModifyVariable(method = "getOrBeginLayer", at = @At("HEAD"), argsOnly = true)
    private ChunkSectionLayer serverflying$translucentLayer(ChunkSectionLayer original) {
        ChunkSectionLayer override = SERVER_FLYING_LAYER_OVERRIDE.get();
        return override == null ? original : override;
    }
}
