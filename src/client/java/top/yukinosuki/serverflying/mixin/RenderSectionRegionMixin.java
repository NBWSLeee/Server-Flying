package top.yukinosuki.serverflying.mixin;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import top.yukinosuki.serverflying.NoclipRenderRegion;

@Mixin(RenderSectionRegion.class)
abstract class RenderSectionRegionMixin implements NoclipRenderRegion {
    @Unique
    private boolean serverflying$translucent;

    @Override
    public boolean serverflying$isTranslucent() {
        return serverflying$translucent;
    }

    @Override
    public void serverflying$setTranslucent(boolean translucent) {
        serverflying$translucent = translucent;
    }
}
