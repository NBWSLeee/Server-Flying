package top.yukinosuki.serverflying.mixin;

import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.client.renderer.rendertype.RenderSetup$TextureBinding")
interface TextureBindingAccessor {
    @Accessor("location")
    Identifier serverflying$textureLocation();
}
