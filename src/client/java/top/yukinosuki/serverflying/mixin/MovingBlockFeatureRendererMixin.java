package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.feature.MovingBlockFeatureRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(MovingBlockFeatureRenderer.class)
abstract class MovingBlockFeatureRendererMixin {
    @ModifyVariable(method = "putBakedQuad", at = @At("HEAD"), argsOnly = true)
    private ChunkSectionLayer serverflying$translucentMovingBlock(ChunkSectionLayer layer) {
        return NoclipRenderState.drawing() ? ChunkSectionLayer.TRANSLUCENT : layer;
    }

    @WrapOperation(method = "putBakedQuad", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/VertexConsumer;putBakedQuad(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/resources/model/geometry/BakedQuad;Lcom/mojang/blaze3d/vertex/QuadInstance;)V"))
    private void serverflying$fadeMovingBlock(VertexConsumer consumer, PoseStack.Pose pose, BakedQuad quad,
            QuadInstance instance, Operation<Void> original) {
        if (!NoclipRenderState.drawing()) {
            original.call(consumer, pose, quad, instance);
            return;
        }
        int color = instance.getColor();
        instance.setColor(ARGB.multiplyAlpha(color, NoclipRenderState.OPACITY));
        try {
            original.call(consumer, pose, quad, instance);
        } finally {
            instance.setColor(color);
        }
    }
}
