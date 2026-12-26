package top.yukinosuki.serverflying;

import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ServerFlying implements ModInitializer {
    static final Logger LOGGER = LoggerFactory.getLogger("Server Flying");
    static final AttachmentType<Boolean> ACTIVE_NOCLIP = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("serverflying", "active_noclip"),
            builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
    static final AttachmentType<Boolean> ACTIVE_INSTANT_STOP = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("serverflying", "active_instant_stop"),
            builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
    static final AttachmentType<Boolean> ACTIVE_TRANSLUCENT_VIEW = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("serverflying", "active_translucent_view"),
            builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
    private static FlyConfig config;
    private static Fly fly;

    static FlyConfig config() {
        return config;
    }

    public static boolean takesFallDamage(ServerPlayer player) {
        return fly != null && fly.takesFallDamage(player);
    }

    public static float flightMovementLimitSquared(ServerPlayer player, float vanillaLimitSquared) {
        return fly == null ? vanillaLimitSquared : fly.flightMovementLimitSquared(player, vanillaLimitSquared);
    }

    public static boolean isNoclipActive(Player player) {
        return hasFlyingOption(player, ACTIVE_NOCLIP);
    }

    public static void beforeLanding(ServerPlayer player) {
        if (fly != null && isNoclipActive(player)) {
            fly.moveToSafetyIfEnabled(player);
        }
    }

    public static boolean isInstantStopActive(Player player) {
        return hasFlyingOption(player, ACTIVE_INSTANT_STOP);
    }

    public static boolean isTranslucentViewActive(Player player) {
        return hasFlyingOption(player, ACTIVE_TRANSLUCENT_VIEW);
    }

    private static boolean hasFlyingOption(Player player, AttachmentType<Boolean> attachment) {
        Abilities abilities = player.getAbilities();
        return abilities.mayfly && abilities.flying && !player.isPassenger() && player.hasAttached(attachment);
    }

    public static Abilities.Packed abilitiesForSave(ServerPlayer player, Abilities.Packed abilities) {
        return fly == null ? abilities : fly.abilitiesForSave(player, abilities);
    }

    public static void afterGameModeChange(ServerPlayer player, boolean wasFlying) {
        if (fly != null) {
            fly.afterGameModeChange(player, wasFlying);
        }
    }

    @Override
    public void onInitialize() {
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir();
            config = new FlyConfig(configDir.resolve("serverflying.properties"));
            AuditLog audit = new AuditLog(configDir.resolve("serverflying-audit.log"));
            fly = new Fly(config, audit);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load Server Flying configuration", exception);
        }
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> fly.register(dispatcher));
        ServerPlayerEvents.JOIN.register(fly::restore);
        ServerPlayerEvents.LEAVE.register(fly::leave);
        ServerPlayerEvents.AFTER_RESPAWN.register(fly::restoreAfterRespawn);
        ServerTickEvents.END_SERVER_TICK.register(fly::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(fly::stop);
    }
}
