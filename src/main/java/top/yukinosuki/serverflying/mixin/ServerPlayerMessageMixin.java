package top.yukinosuki.serverflying.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import top.yukinosuki.serverflying.Messages;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMessageMixin {
    @ModifyVariable(method = "sendSystemMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"),
            argsOnly = true)
    private Component serverflying$localizeMessage(Component message) {
        return Messages.localizeForPlayer(message, (ServerPlayer) (Object) this);
    }
}
