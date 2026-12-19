package top.yukinosuki.serverflying;

import static top.yukinosuki.serverflying.Messages.error;
import static top.yukinosuki.serverflying.Messages.message;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import top.yukinosuki.serverflying.FlyConfig.FlightOption;
import top.yukinosuki.serverflying.FlyConfig.FlightPermission;
import top.yukinosuki.serverflying.mixin.CommandSourceStackAccessor;

public final class Fly {
    private static final float VANILLA_SPEED = 0.05f;
    private static final List<FlightPermission> INDEPENDENT_PERMISSIONS = Arrays.stream(FlightPermission.values())
            .filter(permission -> permission.defaultLevel > 0).toList();
    private static final AttachmentType<Float> SAVED_FLIGHT_SPEED = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath("serverflying", "flight"), Codec.FLOAT.fieldOf("speed").codec());
    private final Map<UUID, FlightState> players = new HashMap<>();
    private final FlyConfig config;

    Fly(FlyConfig config) {
        this.config = config;
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fly")
                .requires(PermissionPredicates.custom(context -> canUse(context)
                        || INDEPENDENT_PERMISSIONS.stream().anyMatch(permission -> canUseFeature(context, permission)), true))
                .executes(context -> toggleFly(context.getSource()))
                .then(Commands.argument("speed", FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.SPEED), true))
                        .executes(context -> setFlySpeed(context.getSource(),
                                FloatArgument.getFloat(context, "speed"))))
                .then(Commands.literal("status")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.STATUS), true))
                        .executes(context -> showStatus(context.getSource())))
                .then(languageCommand())
                .then(Commands.literal("maxSpeed").requires(requirePermission(FlightPermission.MAX_SPEED))
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> message("speed.maximum", config.maxSpeed()), false);
                            return 1;
                        })
                        .then(Commands.argument("multiplier",
                                FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                                .executes(context -> setMaxSpeed(context.getSource(),
                                        FloatArgument.getFloat(context, "multiplier")))))
                .then(Commands.literal("dimension").requires(requirePermission(FlightPermission.DIMENSION))
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(context -> showDimension(context.getSource(),
                                        DimensionArgument.getDimension(context, "dimension")))
                                .then(Commands.argument("allowed", BooleanArgument.bool())
                                        .executes(context -> setDimensionAllowed(context.getSource(),
                                                DimensionArgument.getDimension(context, "dimension"),
                                                BooleanArgument.getBool(context, "allowed"))))))
                .then(fallDamageCommand())
                .then(flightOptionCommand(FlightOption.NOCLIP))
                .then(flightOptionCommand(FlightOption.TRANSLUCENT_VIEW))
                .then(flightOptionCommand(FlightOption.INSTANT_STOP))
                .then(flightOptionCommand(FlightOption.SAFE_EXIT))
                .then(permissionCommand()));
    }

    private LiteralArgumentBuilder<CommandSourceStack> languageCommand() {
        var personal = PermissionPredicates.<CommandSourceStack>custom(
                context -> canUsePersonal(context, FlightPermission.LANGUAGE), true);
        var command = Commands.literal("language")
                .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.LANGUAGE)
                        || canUseFeature(context, FlightPermission.SERVER_LANGUAGE), true))
                .executes(context -> showLanguage(context.getSource(), false));
        var server = Commands.literal("server").requires(requirePermission(FlightPermission.SERVER_LANGUAGE))
                .executes(context -> showLanguage(context.getSource(), true));
        command.then(Commands.literal("default").requires(personal)
                .executes(context -> setLanguage(context.getSource(), false, null)));
        server.then(Commands.literal("default").executes(context -> setLanguage(context.getSource(), true, null)));
        for (String language : Messages.supportedLanguages()) {
            command.then(Commands.literal(language).requires(personal)
                    .executes(context -> setLanguage(context.getSource(), false, language)));
            server.then(Commands.literal(language).executes(context -> setLanguage(context.getSource(), true, language)));
        }
        return command.then(server);
    }

    private int showLanguage(CommandSourceStack source, boolean server) throws CommandSyntaxException {
        if (server) {
            source.sendSuccess(() -> message(config.serverLanguage() == null ? "language.server_default" : "language.server",
                    Messages.serverLanguage()), false);
        } else {
            requireAccess(source, FlightPermission.LANGUAGE);
            ServerPlayer player = source.getPlayerOrException();
            source.sendSuccess(() -> message(config.playerLanguage(player.getUUID()) == null
                    ? "language.player_default" : "language.player", Messages.playerLanguage(player)), false);
        }
        return 1;
    }

    private int setLanguage(CommandSourceStack source, boolean server, String language) throws CommandSyntaxException {
        if (!server) {
            requireAccess(source, FlightPermission.LANGUAGE);
        }
        try {
            if (server) {
                config.setServerLanguage(language);
            } else {
                config.setPlayerLanguage(source.getPlayerOrException().getUUID(), language);
            }
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the Server Flying language preference", exception);
            throw error("save_failed");
        }
        return showLanguage(source, server);
    }

    private LiteralArgumentBuilder<CommandSourceStack> permissionCommand() {
        var set = Commands.literal("set").requires(requirePermission(FlightPermission.MANAGE));
        for (FlightPermission permission : FlightPermission.values()) {
            set.then(Commands.literal(permission.key)
                    .then(Commands.argument("level", IntegerArgument.integer(0, 4))
                            .executes(context -> setPermissionLevel(context.getSource(), permission,
                                    IntegerArgument.getInteger(context, "level")))));
        }
        return Commands.literal("permissions")
                .requires(PermissionPredicates.custom(context -> canUseFeature(context, FlightPermission.MANAGE)
                        || canUseFeature(context, FlightPermission.LIST), true))
                .then(Commands.literal("list").requires(requirePermission(FlightPermission.LIST))
                        .executes(context -> listPermissions(context.getSource())))
                .then(set);
    }

    private int listPermissions(CommandSourceStack source) {
        source.sendSuccess(() -> {
            MutableComponent levels = Component.empty();
            for (FlightPermission permission : FlightPermission.values()) {
                if (permission != FlightPermission.FLY) {
                    levels.append("\n");
                }
                levels.append(permissionLevelText(permission.key, config.permissionLevel(permission)));
            }
            return levels;
        }, false);
        return 1;
    }

    private static Component permissionLevelText(String key, int level) {
        return message("permission.minimum_level", key, level);
    }

    private LiteralArgumentBuilder<CommandSourceStack> fallDamageCommand() {
        return settingCommand("fallDamage", FlightPermission.FALL_DAMAGE, FlightPermission.FALL_DAMAGE_GLOBAL,
                FlightPermission.FALL_DAMAGE_FORCE, "option.fall_damage", config::fallDamage,
                config::globalFallDamage, config::forceFallDamage, this::setPlayerFallDamage, this::setGlobalFallDamage);
    }

    private LiteralArgumentBuilder<CommandSourceStack> flightOptionCommand(FlightOption option) {
        return settingCommand(option.key, option.permission, option.globalPermission, option.forcePermission,
                "option." + option.key, player -> config.playerValue(option, player),
                () -> config.globalValue(option), () -> config.isForced(option),
                (source, enabled) -> setFlightOption(source, option, enabled),
                (source, enabled, forced) -> setGlobalFlightOption(source, option, enabled, forced));
    }

    private LiteralArgumentBuilder<CommandSourceStack> settingCommand(String key, FlightPermission personalPermission,
            FlightPermission globalPermission, FlightPermission forcePermission, String optionKey,
            Predicate<UUID> playerValue, BooleanSupplier globalValue,
            BooleanSupplier forced, PersonalSetting setPersonal, GlobalSetting setGlobal) {
        return Commands.literal(key)
                .requires(PermissionPredicates.custom(context -> canUsePersonal(context, personalPermission)
                        || canUseFeature(context, globalPermission) || canUseFeature(context, forcePermission), true))
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    requireAccess(source, personalPermission);
                    return setPersonal.apply(source, !playerValue.test(source.getPlayerOrException().getUUID()));
                })
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, personalPermission), true))
                        .executes(context -> setPersonal.apply(context.getSource(), BooleanArgument.getBool(context, "enabled"))))
                .then(Commands.literal("default")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, personalPermission), true))
                        .executes(context -> setPersonal.apply(context.getSource(), null)))
                .then(Commands.literal("global")
                        .requires(PermissionPredicates.custom(context -> canUseFeature(context, globalPermission)
                                || canUseFeature(context, forcePermission), true))
                        .executes(context -> changeGlobalValue(context.getSource(), globalPermission, forcePermission,
                                optionKey, !globalValue.getAsBoolean(), forced.getAsBoolean(), setGlobal))
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> changeGlobalValue(context.getSource(), globalPermission, forcePermission,
                                        optionKey, BooleanArgument.getBool(context, "enabled"), forced.getAsBoolean(), setGlobal))
                                .then(Commands.literal("force")
                                        .requires(PermissionPredicates.custom(context -> canUseFeature(context, globalPermission)
                                                && canUseFeature(context, forcePermission), true))
                                        .executes(context -> setGlobal.apply(context.getSource(),
                                                BooleanArgument.getBool(context, "enabled"), true))))
                        .then(Commands.literal("force").requires(requirePermission(forcePermission))
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobal.apply(context.getSource(), globalValue.getAsBoolean(),
                                                BooleanArgument.getBool(context, "locked"))))));
    }

    private int changeGlobalValue(CommandSourceStack source, FlightPermission globalPermission,
            FlightPermission forcePermission, String optionKey, boolean enabled, boolean forced, GlobalSetting setGlobal)
            throws CommandSyntaxException {
        requireFeature(source, globalPermission);
        if (forced && !canUseFeature(source, forcePermission)) {
            throw error("setting_locked", message(optionKey));
        }
        return setGlobal.apply(source, enabled, forced);
    }

    @FunctionalInterface
    private interface PersonalSetting {
        int apply(CommandSourceStack source, Boolean enabled) throws CommandSyntaxException;
    }

    @FunctionalInterface
    private interface GlobalSetting {
        int apply(CommandSourceStack source, boolean enabled, boolean forced) throws CommandSyntaxException;
    }

    private Predicate<CommandSourceStack> requirePermission(FlightPermission permission) {
        return PermissionPredicates.custom(context -> canUseFeature(context, permission), true);
    }

    private boolean canUse(PermissionContextOwner owner) {
        return canUseFeature(owner, FlightPermission.FLY);
    }

    private boolean canUseFeature(PermissionContextOwner owner, FlightPermission permission) {
        return owner.getPermissionContext().permissionLevel().id() >= config.permissionLevel(permission)
                && owner.checkPermission(permission.node, Boolean.TRUE);
    }

    private boolean canUsePersonal(PermissionContextOwner owner, FlightPermission permission) {
        return canUse(owner) && canUseFeature(owner, permission);
    }

    private void requireFeature(CommandSourceStack source, FlightPermission permission) throws CommandSyntaxException {
        int level = config.permissionLevel(permission);
        if (source.getPermissionContext().permissionLevel().id() < level) {
            throw error("permission_denied", permissionLevelText(permission.key, level));
        }
        if (!source.checkPermission(permission.node, Boolean.TRUE)) {
            throw error("permission_denied", permission.key);
        }
    }

    private void requireAccess(CommandSourceStack source, FlightPermission permission) throws CommandSyntaxException {
        requireFeature(source, FlightPermission.FLY);
        if (permission != FlightPermission.FLY) {
            requireFeature(source, permission);
        }
    }

    private boolean allowsDimension(ServerPlayer player) {
        return config.allowsDimension(player.level().dimension().identifier());
    }

    private int toggleFly(CommandSourceStack source) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.FLY);
        ServerPlayer player = source.getPlayerOrException();
        if (player.hasAttached(SAVED_FLIGHT_SPEED)) {
            disable(player);
            source.sendSuccess(() -> message("flight.disabled"), false);
        } else {
            if (!allowsDimension(player)) {
                throw error("dimension_denied");
            }
            float speed = player.getAbilities().getFlyingSpeed();
            player.setAttached(SAVED_FLIGHT_SPEED, speed);
            enable(player, speed, true);
            source.sendSuccess(() -> message("flight.enabled"), false);
        }
        return 1;
    }

    void restore(ServerPlayer player) {
        Float speed = player.getAttached(SAVED_FLIGHT_SPEED);
        if (speed == null) {
            return;
        }
        boolean permitted = canUse(player);
        if (!permitted || !allowsDimension(player) || !canUseFeature(player, FlightPermission.NOCLIP)
                || !config.playerValue(FlightOption.NOCLIP, player.getUUID())) {
            moveToSafetyIfEnabled(player);
        }
        if (!permitted) {
            player.removeAttached(SAVED_FLIGHT_SPEED);
        } else if (allowsDimension(player)) {
            enable(player, speed, true);
        }
    }

    void restoreAfterRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        players.remove(oldPlayer.getUUID());
        Float speed = oldPlayer.getAttached(SAVED_FLIGHT_SPEED);
        if (speed == null) {
            return;
        }
        if (canUse(newPlayer)) {
            newPlayer.setAttached(SAVED_FLIGHT_SPEED, speed);
            if (allowsDimension(newPlayer)) {
                enable(newPlayer, speed, alive && oldPlayer.getAbilities().flying);
                return;
            }
        } else {
            newPlayer.removeAttached(SAVED_FLIGHT_SPEED);
        }
        refreshFlightOptions(newPlayer);
    }

    private void enable(ServerPlayer player, float speed, boolean flying) {
        Abilities abilities = player.getAbilities();
        players.put(player.getUUID(), new FlightState(player.gameMode(), abilities.mayfly, abilities.getFlyingSpeed()));
        abilities.mayfly = true;
        abilities.flying = flying || player.isSpectator();
        abilities.setFlyingSpeed(effectiveSpeed(player, speed));
        player.resetFallDistance();
        refreshFlightOptions(player);
        player.onUpdateAbilities();
    }

    void afterGameModeChange(ServerPlayer player, boolean wasFlying) {
        UUID id = player.getUUID();
        FlightState previous = players.get(id);
        if (previous == null) {
            return;
        }
        if (!canUse(player)) {
            disable(player);
            return;
        }
        if (!allowsDimension(player)) {
            clearAbilities(player);
            return;
        }
        Abilities abilities = player.getAbilities();
        players.put(id, new FlightState(player.gameMode(), abilities.mayfly, previous.speedBefore()));
        abilities.mayfly = true;
        abilities.flying = wasFlying || player.isSpectator();
        abilities.setFlyingSpeed(effectiveSpeed(player, player.getAttachedOrThrow(SAVED_FLIGHT_SPEED)));
        refreshFlightOptions(player);
    }

    private int setFlySpeed(CommandSourceStack source, float speed) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.SPEED);
        ServerPlayer player = source.getPlayerOrException();
        if (!allowsDimension(player)) {
            throw error("dimension_denied");
        }
        if (!players.containsKey(player.getUUID())) {
            throw error("enable_flight");
        }
        if (speed > config.maxSpeed()) {
            throw error("speed_limit", config.maxSpeed());
        }
        float flyingSpeed = VANILLA_SPEED * speed;
        player.setAttached(SAVED_FLIGHT_SPEED, flyingSpeed);
        player.getAbilities().setFlyingSpeed(flyingSpeed);
        player.onUpdateAbilities();
        source.sendSuccess(() -> message("speed.set", speed), false);
        return 1;
    }

    private float effectiveSpeed(ServerPlayer player, float savedSpeed) {
        float permittedSpeed = canUseFeature(player, FlightPermission.SPEED) ? savedSpeed : VANILLA_SPEED;
        return Math.clamp(permittedSpeed, VANILLA_SPEED * FlyConfig.MIN_SPEED, VANILLA_SPEED * config.maxSpeed());
    }

    private int setMaxSpeed(CommandSourceStack source, float speed) throws CommandSyntaxException {
        try {
            config.setMaxSpeed(speed);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the maximum flight speed", exception);
            throw error("save_failed");
        }
        tick(source.getServer());
        source.sendSuccess(() -> message("speed.maximum_set", speed), true);
        return 1;
    }

    private int showDimension(CommandSourceStack source, ServerLevel level) {
        Identifier id = level.dimension().identifier();
        source.sendSuccess(() -> message("dimension.setting", id.toString(), enabledText(config.allowsDimension(id))), false);
        return 1;
    }

    private int setDimensionAllowed(CommandSourceStack source, ServerLevel level, boolean allowed)
            throws CommandSyntaxException {
        Identifier id = level.dimension().identifier();
        try {
            config.setDimensionAllowed(id, allowed);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the Server Flying setting for {}", id, exception);
            throw error("save_failed");
        }
        tick(source.getServer());
        source.sendSuccess(() -> message("dimension.setting", id.toString(), enabledText(allowed)), true);
        return 1;
    }

    private int showStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        UUID id = player.getUUID();
        Abilities abilities = player.getAbilities();
        Float savedSpeed = player.getAttached(SAVED_FLIGHT_SPEED);
        String state = players.containsKey(id) ? (abilities.flying ? "flying" : "grounded")
                : savedSpeed != null ? "paused" : "disabled";
        Component speed = savedSpeed == null
                ? message("status.speed", speedMultiplier(abilities.getFlyingSpeed()), config.maxSpeed())
                : message("status.speed_saved", speedMultiplier(abilities.getFlyingSpeed()), config.maxSpeed(),
                        speedMultiplier(savedSpeed));
        source.sendSuccess(() -> Component.empty()
                .append(message("status.flight", message("state." + state))).append("\n")
                .append(speed).append("\n")
                .append(message("status.dimension", player.level().dimension().identifier().toString(),
                        message(allowsDimension(player) ? "state.allowed" : "state.disabled"))).append("\n")
                .append(message("status.fall_damage", enabledText(fallDamageEnabled(player)),
                        message(canUseFeature(player, FlightPermission.FALL_DAMAGE)
                                ? config.fallDamageSource(id) : settingSource(config.forceFallDamage())))).append("\n")
                .append(message("status.noclip", enabledText(config.playerValue(FlightOption.NOCLIP, id)),
                        message(config.source(FlightOption.NOCLIP, id)),
                        message(ServerFlying.isNoclipActive(player) ? "state.active" : "state.inactive"))).append("\n")
                .append(message("status.translucent_view", enabledText(config.playerValue(FlightOption.TRANSLUCENT_VIEW, id)),
                        message(config.source(FlightOption.TRANSLUCENT_VIEW, id)),
                        message(ServerFlying.isTranslucentViewActive(player) ? "state.active" : "state.inactive"))).append("\n")
                .append(message("status.instant_stop", enabledText(config.playerValue(FlightOption.INSTANT_STOP, id)),
                        message(config.source(FlightOption.INSTANT_STOP, id)),
                        message(ServerFlying.isInstantStopActive(player) ? "state.active" : "state.inactive"))).append("\n")
                .append(message("status.safe_exit", enabledText(safeExitEnabled(player)),
                        message(canUseFeature(player, FlightPermission.SAFE_EXIT)
                                ? config.source(FlightOption.SAFE_EXIT, id)
                                : settingSource(config.isForced(FlightOption.SAFE_EXIT))))).append("\n")
                .append(message("status.permissions", enabledText(canUse(player)),
                        enabledText(canUseFeature(player, FlightPermission.SPEED)),
                        enabledText(canUseFeature(player, FlightPermission.NOCLIP)))), false);
        return 1;
    }

    private static float speedMultiplier(float speed) {
        return Math.round(speed / VANILLA_SPEED * 1000) / 1000.0f;
    }

    private static Component enabledText(boolean value) {
        return message(value ? "state.enabled" : "state.disabled");
    }

    private static String settingSource(boolean forced) {
        return forced ? "setting.source.locked" : "setting.source.global";
    }

    private int setPlayerFallDamage(CommandSourceStack source, Boolean enabled) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.FALL_DAMAGE);
        if (config.forceFallDamage()) {
            throw error("setting_locked", message("option.fall_damage"));
        }
        UUID player = source.getPlayerOrException().getUUID();
        try {
            config.setPlayerFallDamage(player, enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save player fall damage setting for {}", player, exception);
            throw error("save_failed");
        }
        source.sendSuccess(() -> message(enabled == null ? "setting.personal_default" : "setting.personal",
                message("option.fall_damage"), enabledText(config.fallDamage(player))), false);
        return 1;
    }

    private int setGlobalFallDamage(CommandSourceStack source, boolean enabled, boolean forced)
            throws CommandSyntaxException {
        try {
            config.setGlobalFallDamage(enabled, forced);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save global fall damage setting", exception);
            throw error("save_failed");
        }
        announceGlobalSetting(source, "option.fall_damage", enabled, forced);
        return 1;
    }

    private int setFlightOption(CommandSourceStack source, FlightOption option, Boolean enabled)
            throws CommandSyntaxException {
        requireAccess(source, option.permission);
        if (config.isForced(option)) {
            throw error("setting_locked", message("option." + option.key));
        }
        ServerPlayer player = source.getPlayerOrException();
        try {
            config.setPlayerValue(option, player.getUUID(), enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying {} setting for {}",
                    option.label, player.getUUID(), exception);
            throw error("save_failed");
        }
        refreshFlightOptions(player);
        source.sendSuccess(() -> message(enabled == null ? "setting.personal_default" : "setting.personal",
                message("option." + option.key), enabledText(config.playerValue(option, player.getUUID()))), false);
        return 1;
    }

    private int setGlobalFlightOption(CommandSourceStack source, FlightOption option,
            boolean enabled, boolean forced) throws CommandSyntaxException {
        try {
            config.setGlobalValue(option, enabled, forced);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the global Server Flying {} setting", option.label, exception);
            throw error("save_failed");
        }
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            refreshFlightOptions(player);
        }
        announceGlobalSetting(source, "option." + option.key, enabled, forced);
        return 1;
    }

    private static void announceGlobalSetting(CommandSourceStack source, String optionKey, boolean enabled, boolean forced) {
        if (source.isSilent()) {
            return;
        }
        Component announcement = message(forced ? "setting.global_locked" : "setting.global",
                message(optionKey), enabledText(enabled));
        MinecraftServer server = source.getServer();
        server.getPlayerList().broadcastSystemMessage(announcement, false);

        // The broadcast already reaches the console and players. RCON and command blocks need a separate reply.
        var feedbackSource = ((CommandSourceStackAccessor) source).serverflying$getSource();
        if (feedbackSource != server && server.getPlayerList().getPlayers().stream()
                .noneMatch(player -> player.commandSource() == feedbackSource)) {
            source.sendSuccess(() -> announcement, false);
        }
    }

    boolean takesFallDamage(ServerPlayer player) {
        FlightState state = players.get(player.getUUID());
        return state != null && !state.allowedBefore() && state.gameMode() == player.gameMode()
                && !player.isCreative() && !player.isSpectator() && !player.getAbilities().flying
                && fallDamageEnabled(player);
    }

    private boolean fallDamageEnabled(ServerPlayer player) {
        return canUseFeature(player, FlightPermission.FALL_DAMAGE)
                ? config.fallDamage(player.getUUID()) : config.globalFallDamage();
    }

    float flightMovementLimitSquared(ServerPlayer player, float vanillaLimitSquared) {
        Abilities abilities = player.getAbilities();
        Float savedSpeed = player.getAttached(SAVED_FLIGHT_SPEED);
        if (!abilities.mayfly || !abilities.flying || !players.containsKey(player.getUUID())
                || savedSpeed == null || !allowsDimension(player) || !canUse(player)) {
            return vanillaLimitSquared;
        }

        float approvedSpeed = Math.min(abilities.getFlyingSpeed(), effectiveSpeed(player, savedSpeed));
        if (!Float.isFinite(approvedSpeed) || approvedSpeed <= 0) {
            return vanillaLimitSquared;
        }
        // Horizontal sprint acceleration is twice the flight ability speed. Vertical input adds three times
        // that speed. Divide by the fraction of velocity lost per tick to bound sustained flight on both axes.
        double horizontalSpeed = 2.0 * approvedSpeed / (1.0 - 0.91f);
        double verticalSpeed = 3.0 * approvedSpeed / (1.0 - 0.6);
        double flightLimitSquared = horizontalSpeed * horizontalSpeed + verticalSpeed * verticalSpeed;
        return (float) Math.max(vanillaLimitSquared, flightLimitSquared);
    }

    void moveToSafetyIfEnabled(ServerPlayer player) {
        if (safeExitEnabled(player)) {
            NoclipExit.moveToSafety(player);
        }
    }

    private boolean safeExitEnabled(ServerPlayer player) {
        return canUseFeature(player, FlightPermission.SAFE_EXIT)
                ? config.playerValue(FlightOption.SAFE_EXIT, player.getUUID()) : config.globalValue(FlightOption.SAFE_EXIT);
    }

    private void refreshFlightOptions(ServerPlayer player) {
        UUID id = player.getUUID();
        boolean canFly = players.containsKey(id) && allowsDimension(player) && canUse(player);
        boolean noclip = canFly && canUseFeature(player, FlightPermission.NOCLIP)
                && config.playerValue(FlightOption.NOCLIP, id);
        if (!noclip && ServerFlying.isNoclipActive(player)) {
            moveToSafetyIfEnabled(player);
        }
        syncFlightOption(player, ServerFlying.ACTIVE_NOCLIP, noclip);
        syncFlightOption(player, ServerFlying.ACTIVE_TRANSLUCENT_VIEW,
                canFly && canUseFeature(player, FlightPermission.TRANSLUCENT_VIEW)
                        && config.playerValue(FlightOption.TRANSLUCENT_VIEW, id));
        syncFlightOption(player, ServerFlying.ACTIVE_INSTANT_STOP,
                canFly && canUseFeature(player, FlightPermission.INSTANT_STOP)
                        && config.playerValue(FlightOption.INSTANT_STOP, id));
    }

    private static void syncFlightOption(ServerPlayer player, AttachmentType<Boolean> attachment, boolean enabled) {
        if (enabled != player.hasAttached(attachment)) {
            player.setAttached(attachment, enabled ? Boolean.TRUE : null);
        }
    }

    private int setPermissionLevel(CommandSourceStack source, FlightPermission permission, int level) {
        try {
            config.setPermissionLevel(permission, level);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying configuration", exception);
            source.sendFailure(message("error.save_access_failed"));
            return 0;
        }
        MinecraftServer server = source.getServer();
        tick(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(player);
        }
        source.sendSuccess(() -> permissionLevelText(permission.key, level), true);
        return 1;
    }

    void disable(ServerPlayer player) {
        player.removeAttached(SAVED_FLIGHT_SPEED);
        clearAbilities(player);
    }

    void leave(ServerPlayer player) {
        // Login rechecks the saved flight and can relocate a player who logged out inside a block.
        syncFlightOption(player, ServerFlying.ACTIVE_NOCLIP, false);
        clearAbilities(player);
    }

    private void clearAbilities(ServerPlayer player) {
        FlightState previous = players.remove(player.getUUID());
        refreshFlightOptions(player);
        if (previous == null) {
            return;
        }
        Abilities abilities = player.getAbilities();
        abilities.apply(withoutModFlight(player, abilities.pack(), previous));
        player.resetFallDistance();
        player.onUpdateAbilities();
    }

    Abilities.Packed abilitiesForSave(ServerPlayer player, Abilities.Packed abilities) {
        FlightState state = players.get(player.getUUID());
        return state == null ? abilities : withoutModFlight(player, abilities, state);
    }

    private static Abilities.Packed withoutModFlight(ServerPlayer player, Abilities.Packed abilities, FlightState state) {
        boolean canFly = player.isCreative() || player.isSpectator()
                || (player.gameMode() == state.gameMode() && state.allowedBefore());
        return new Abilities.Packed(abilities.invulnerable(), player.isSpectator(), canFly,
                abilities.instabuild(), abilities.mayBuild(), state.speedBefore(), abilities.walkingSpeed());
    }

    void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            reconcileFlight(player);
        }
    }

    private void reconcileFlight(ServerPlayer player) {
        Float savedSpeed = player.getAttached(SAVED_FLIGHT_SPEED);
        if (savedSpeed == null) {
            return;
        }
        if (!canUse(player)) {
            disable(player);
        } else if (!allowsDimension(player)) {
            if (players.containsKey(player.getUUID())) {
                clearAbilities(player);
                player.sendSystemMessage(message("flight.paused"));
            }
        } else if (!players.containsKey(player.getUUID())) {
            enable(player, savedSpeed, true);
            player.sendSystemMessage(message("flight.resumed"));
        } else {
            refreshFlightOptions(player);
            float speed = effectiveSpeed(player, savedSpeed);
            if (player.getAbilities().getFlyingSpeed() != speed) {
                player.getAbilities().setFlyingSpeed(speed);
                player.onUpdateAbilities();
            }
        }
    }

    void stop(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            leave(player);
        }
        players.clear();
    }

    private record FlightState(GameType gameMode, boolean allowedBefore, float speedBefore) {
    }

}
