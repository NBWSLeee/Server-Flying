package top.yukinosuki.serverflying;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

public final class PhaseRenderState {
    public static final RenderStateDataKey<Boolean> PHASING = RenderStateDataKey.create();

    private PhaseRenderState() {
    }
}
