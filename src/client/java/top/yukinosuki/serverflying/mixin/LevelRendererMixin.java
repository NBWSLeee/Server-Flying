package top.yukinosuki.serverflying.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import top.yukinosuki.serverflying.NoclipRenderState;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @WrapMethod(method = "render")
    private void serverflying$drawLevel(GraphicsResourceAllocator allocator, boolean outline, CameraRenderState camera,
            GpuBufferSlice fog, boolean sky, Operation<Void> original) {
        NoclipRenderState.draw(NoclipRenderState.active(camera), () -> original.call(allocator, outline, camera, fog, sky));
    }

    @WrapMethod(method = "submitBlockEntities")
    private void serverflying$submitBlockEntities(PoseStack pose, LevelRenderState state, SubmitNodeCollector collector,
            Operation<Void> original) {
        NoclipRenderState.submitBlockEntities(() -> original.call(pose, state, collector));
    }
}
