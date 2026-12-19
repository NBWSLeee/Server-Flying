package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(SubmitNodeCollection.class)
abstract class SubmitNodeCollectionMixin {
    @WrapMethod(method = "submitModel")
    private <S> void serverflying$fadeBlockEntityModel(Model<? super S> model, S state, PoseStack pose,
            RenderType type, int light, int overlay, int tint, UvMapping uv, int outline, Operation<Void> original) {
        if (NoclipRenderState.drawingBlockEntities() && !type.isOutline()
                && type.format() == DefaultVertexFormat.ENTITY) {
            RenderSetupTextureAccessor setup = (RenderSetupTextureAccessor) (Object)
                    ((RenderTypeTextureAccessor) type).serverflying$renderSetup();
            if (setup.serverflying$textures().get("Sampler0") instanceof TextureBindingAccessor binding) {
                type = RenderTypes.entityTranslucent(binding.serverflying$textureLocation());
                tint = ARGB.multiplyAlpha(tint, NoclipRenderState.OPACITY);
            }
        }
        original.call(model, state, pose, type, light, overlay, tint, uv, outline);
    }

    @ModifyExpressionValue(method = "submitMovingBlock", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;hasMaterialFlag(I)Z"))
    private boolean serverflying$sortMovingBlocksAsTranslucent(boolean translucent) {
        return translucent || NoclipRenderState.drawing();
    }
}
