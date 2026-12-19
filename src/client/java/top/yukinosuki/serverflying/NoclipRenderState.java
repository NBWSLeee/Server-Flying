package top.yukinosuki.serverflying;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

public final class NoclipRenderState {
    public static final RenderStateDataKey<Boolean> TRANSLUCENT_TERRAIN = RenderStateDataKey.create();
    public static final float OPACITY = 0.25f;
    private static final Map<RenderPipeline, RenderPipeline> TERRAIN_PIPELINES = new HashMap<>();
    // Draw calls use the extracted camera state on the render thread.
    private static final ThreadLocal<Boolean> DRAWING = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> BLOCK_ENTITIES = new ThreadLocal<>();

    private NoclipRenderState() {
    }

    public static boolean active(CameraRenderState camera) {
        return camera.getDataOrDefault(TRANSLUCENT_TERRAIN, false);
    }

    public static boolean drawing() {
        return Boolean.TRUE.equals(DRAWING.get());
    }

    public static boolean drawingBlockEntities() {
        return Boolean.TRUE.equals(BLOCK_ENTITIES.get());
    }

    public static void draw(boolean enabled, Runnable draw) {
        withFlag(DRAWING, enabled, draw);
    }

    public static void submitBlockEntities(Runnable submit) {
        withFlag(BLOCK_ENTITIES, drawing(), submit);
    }

    private static void withFlag(ThreadLocal<Boolean> flag, boolean enabled, Runnable action) {
        Boolean previous = flag.get();
        flag.set(enabled);
        try {
            action.run();
        } finally {
            if (previous == null) {
                flag.remove();
            } else {
                flag.set(previous);
            }
        }
    }

    public static RenderPipeline translucentTerrain(RenderPipeline base) {
        return TERRAIN_PIPELINES.computeIfAbsent(base, pipeline -> {
            ShaderDefines defines = pipeline.getShaderDefines().withOverrides(
                    ShaderDefines.builder().define("SERVER_FLYING_TERRAIN_ALPHA", OPACITY).build());
            var colors = pipeline.getColorTargetStates();
            RenderPipeline.Snippet state = new RenderPipeline.Snippet(pipeline.getShaders(), Optional.of(defines),
                    Optional.of(pipeline.getBindGroupLayouts()), colors.toArray(ColorTargetState[]::new),
                    colors.size(), Optional.ofNullable(pipeline.getDepthStencilState()),
                    Optional.of(pipeline.getPolygonMode()), Optional.of(false),
                    pipeline.getVertexFormatBindings().toArray(VertexFormat[]::new),
                    Optional.of(pipeline.getPrimitiveTopology()), pipeline.pushConstantSize());
            return RenderPipeline.builder(state).withLocation(Identifier.fromNamespaceAndPath("serverflying",
                    "pipeline/noclip/" + pipeline.getLocation().getPath())).build();
        });
    }
}
