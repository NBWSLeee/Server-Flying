package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
    @ModifyArg(method = "submit", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitBlockSprite(Lnet/minecraft/resources/Identifier;FFFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"),
            index = 7)
    private int serverflying$fadeBlockOverlay(int color, @Local(argsOnly = true) CameraRenderState camera) {
        return camera.getDataOrDefault(NoclipRenderState.NOCLIP, false) ? ARGB.multiplyAlpha(color, 0.25f) : color;
    }
}
