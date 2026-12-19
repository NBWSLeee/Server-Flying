package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
    @WrapWithCondition(method = "submit", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitBlockSprite(Lnet/minecraft/resources/Identifier;FFFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private boolean serverflying$showBlockOverlay(Identifier texture, float u0, float v0, float u1, float v1,
            PoseStack pose, SubmitNodeCollector collector, int color, @Local(argsOnly = true) CameraRenderState camera) {
        return !NoclipRenderState.active(camera);
    }
}
