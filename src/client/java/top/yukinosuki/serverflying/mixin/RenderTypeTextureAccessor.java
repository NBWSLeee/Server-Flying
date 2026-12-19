package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.class)
interface RenderTypeTextureAccessor {
    @Accessor("state")
    RenderSetup serverflying$renderSetup();
}
