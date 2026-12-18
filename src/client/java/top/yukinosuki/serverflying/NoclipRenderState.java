package top.yukinosuki.serverflying;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

public final class NoclipRenderState {
    public static final RenderStateDataKey<Boolean> NOCLIP = RenderStateDataKey.create();

    private NoclipRenderState() {
    }
}
