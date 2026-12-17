package top.yukinosuki.serverflying.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.rcon.RconConsoleSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import top.yukinosuki.serverflying.Messages;

@Mixin({MinecraftServer.class, RconConsoleSource.class})
abstract class ServerConsoleMessageMixin {
    @ModifyVariable(method = "sendSystemMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"),
            argsOnly = true)
    private Component serverflying$localizeConsoleMessage(Component message) {
        return Messages.localizeForServer(message);
    }
}
