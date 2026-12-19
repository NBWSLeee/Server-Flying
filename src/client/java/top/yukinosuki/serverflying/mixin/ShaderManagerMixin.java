package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShaderManager.class)
abstract class ShaderManagerMixin {
    @ModifyExpressionValue(method = "loadShader", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/packs/resources/Resource;readAllAsString()Ljava/lang/String;"))
    private static String serverflying$applyTerrainOpacity(String source, Identifier resource) {
        if (!resource.equals(Identifier.withDefaultNamespace("shaders/core/terrain.fsh"))) {
            return source;
        }
        // Keep texture cutouts intact and apply opacity in both vanilla transparency passes.
        return source.replace("    #ifdef OIT_ALPHA_ONLY\n    executeAlphaOnlyPhase", """
                    #ifdef SERVER_FLYING_TERRAIN_ALPHA
                    color.a *= SERVER_FLYING_TERRAIN_ALPHA;
                    #endif
                    #ifdef OIT_ALPHA_ONLY
                    executeAlphaOnlyPhase""");
    }
}
