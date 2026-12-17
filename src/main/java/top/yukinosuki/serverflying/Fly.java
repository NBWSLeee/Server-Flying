package top.yukinosuki.serverflying;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.serialization.Codec;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import top.yukinosuki.serverflying.FlyConfig.FlightOption;
import top.yukinosuki.serverflying.FlyConfig.FlightPermission;

public final class Fly {
    private static final float VANILLA_SPEED = 0.05f;
    private static final SimpleCommandExceptionType FLIGHT_DENIED = new SimpleCommandExceptionType(
            Component.literal("You do not have permission to use Server Flying."));
    private static final SimpleCommandExceptionType SPEED_DENIED = new SimpleCommandExceptionType(
            Component.literal("You do not have permission to change flight speed."));
    private static final SimpleCommandExceptionType PHASE_DENIED = new SimpleCommandExceptionType(
            Component.literal("You do not have permission to use phasing."));
    private static final SimpleCommandExceptionType DIMENSION_DENIED = new SimpleCommandExceptionType(
            Component.literal("Server Flying is disabled in this dimension."));
    private static final SimpleCommandExceptionType OPERATORS_ONLY = new SimpleCommandExceptionType(
            Component.literal("Flight is restricted to operators."));
    private static final SimpleCommandExceptionType NOT_ENABLED = new SimpleCommandExceptionType(
            Component.literal("Enable flight with /fly before setting its speed."));
    private static final SimpleCommandExceptionType SAVE_FAILED = new SimpleCommandExceptionType(
            Component.literal("Could not save Server Flying settings. Check the server log."));
    private static final SimpleCommandExceptionType FALL_DAMAGE_LOCKED = new SimpleCommandExceptionType(
            Component.literal("The server has locked Server Flying fall damage for all players."));
    private static final PermissionProviderCheck<CommandSourceStack> OPERATOR = new PermissionProviderCheck<>(
            CommandPermissionLevels.LEVEL_GAMEMASTERS);
    private static final AttachmentType<Float> SAVED_FLIGHT_SPEED = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath("serverflying", "flight"), Codec.FLOAT.fieldOf("speed").codec());
    private final Map<UUID, FlightState> players = new HashMap<>();
    private final FlyConfig config;

    Fly(FlyConfig config) {
        this.config = config;
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fly")
                .requires(PermissionPredicates.custom(context -> isOperator(context) || canUse(context), true))
                .executes(context -> toggleFly(context.getSource()))
                .then(Commands.argument("speed", FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                        .executes(context -> setFlySpeed(context.getSource(),
                                FloatArgument.getFloat(context, "speed"))))
                .then(Commands.literal("status").executes(context -> showStatus(context.getSource())))
                .then(Commands.literal("maxSpeed").requires(OPERATOR)
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.literal("Maximum flight speed: "
                                    + config.maxSpeed() + "x"), false);
                            return 1;
                        })
                        .then(Commands.argument("multiplier",
                                FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                                .executes(context -> setMaxSpeed(context.getSource(),
                                        FloatArgument.getFloat(context, "multiplier")))))
                .then(Commands.literal("dimension").requires(OPERATOR)
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(context -> showDimension(context.getSource(),
                                        DimensionArgument.getDimension(context, "dimension")))
                                .then(Commands.argument("allowed", BooleanArgument.bool())
                                        .executes(context -> setDimensionAllowed(context.getSource(),
                                                DimensionArgument.getDimension(context, "dimension"),
                                                BooleanArgument.getBool(context, "allowed"))))))
                .then(fallDamageCommand())
                .then(flightOptionCommand(FlightOption.PHASE))
                .then(flightOptionCommand(FlightOption.INSTANT_STOP))
                .then(flightOptionCommand(FlightOption.SAFE_EXIT))
                .then(permissionCommand()));
    }

    private LiteralArgumentBuilder<CommandSourceStack> permissionCommand() {
        LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal("permissions").requires(OPERATOR);
        for (FlightPermission permission : FlightPermission.values()) {
            command.then(Commands.literal(permission.key).then(operatorsOnlyCommand(permission)));
        }
        return command;
    }

    private LiteralArgumentBuilder<CommandSourceStack> operatorsOnlyCommand(FlightPermission permission) {
        return Commands.literal("operatorsOnly")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal("Operators only for "
                            + permission.key + ": " + config.operatorsOnly(permission)), false);
                    return 1;
                })
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .executes(context -> setOperatorsOnly(context.getSource(), permission,
                                BooleanArgument.getBool(context, "enabled"))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> fallDamageCommand() {
        return Commands.literal("fallDamage")
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    return setPlayerFallDamage(source, !config.fallDamage(source.getPlayerOrException().getUUID()));
                })
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .executes(context -> setPlayerFallDamage(context.getSource(),
                                BooleanArgument.getBool(context, "enabled"))))
                .then(Commands.literal("default")
                        .executes(context -> setPlayerFallDamage(context.getSource(), null)))
                .then(Commands.literal("global").requires(OPERATOR)
                        .executes(context -> setGlobalFallDamage(context.getSource(),
                                !config.globalFallDamage(), config.forceFallDamage()))
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> setGlobalFallDamage(context.getSource(),
                                        BooleanArgument.getBool(context, "enabled"), config.forceFallDamage()))
                                .then(Commands.literal("force")
                                        .executes(context -> setGlobalFallDamage(context.getSource(),
                                                BooleanArgument.getBool(context, "enabled"), true))))
                        .then(Commands.literal("force")
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobalFallDamage(context.getSource(),
                                                config.globalFallDamage(), BooleanArgument.getBool(context, "locked"))))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> flightOptionCommand(FlightOption option) {
        return Commands.literal(option.key)
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    UUID playerId = source.getPlayerOrException().getUUID();
                    return setFlightOption(source, option, !config.playerValue(option, playerId));
                })
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .executes(context -> setFlightOption(context.getSource(), option,
                                BooleanArgument.getBool(context, "enabled"))))
                .then(Commands.literal("default")
                        .executes(context -> setFlightOption(context.getSource(), option, null)))
                .then(Commands.literal("global").requires(OPERATOR)
                        .executes(context -> setGlobalFlightOption(context.getSource(), option,
                                !config.globalValue(option), config.isForced(option)))
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> setGlobalFlightOption(context.getSource(), option,
                                        BooleanArgument.getBool(context, "enabled"), config.isForced(option)))
                                .then(Commands.literal("force")
                                        .executes(context -> setGlobalFlightOption(context.getSource(), option,
                                                BooleanArgument.getBool(context, "enabled"), true))))
                        .then(Commands.literal("force")
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobalFlightOption(context.getSource(), option,
                                                config.globalValue(option),
                                                BooleanArgument.getBool(context, "locked"))))));
    }

    private static boolean isOperator(PermissionContextOwner owner) {
        return owner.getPermissionContext().permissionLevel().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
    }

    private boolean canUse(PermissionContextOwner owner) {
        return (!config.operatorsOnly(FlightPermission.FLY) || isOperator(owner))
                && owner.checkPermission(FlightPermission.FLY.node, Boolean.TRUE);
    }

    private boolean canUseFeature(ServerPlayer player, FlightPermission permission) {
        return player.checkPermission(permission.node, !config.operatorsOnly(permission) || isOperator(player));
    }

    private void requireAccess(CommandSourceStack source) throws CommandSyntaxException {
        if (!canUse(source)) {
            throw (config.operatorsOnly(FlightPermission.FLY) && !isOperator(source)
                    ? OPERATORS_ONLY : FLIGHT_DENIED).create();
        }
    }

    private boolean allowsDimension(ServerPlayer player) {
        return config.allowsDimension(player.level().dimension().identifier());
    }

    private int toggleFly(CommandSourceStack source) throws CommandSyntaxException {
        requireAccess(source);
        ServerPlayer player = source.getPlayerOrException();
        if (player.hasAttached(SAVED_FLIGHT_SPEED)) {
            disable(player);
            source.sendSuccess(() -> Component.literal("Flying disabled!"), false);
        } else {
            if (!allowsDimension(player)) {
                throw DIMENSION_DENIED.create();
            }
            float speed = player.getAbilities().getFlyingSpeed();
            player.setAttached(SAVED_FLIGHT_SPEED, speed);
            enable(player, speed, true);
            source.sendSuccess(() -> Component.literal("Flying enabled!"), false);
        }
        return 1;
    }

    void restore(ServerPlayer player) {
        Float speed = player.getAttached(SAVED_FLIGHT_SPEED);
        if (speed == null) {
            return;
        }
        boolean permitted = canUse(player);
        if (!permitted || !allowsDimension(player) || !canUseFeature(player, FlightPermission.PHASE)
                || !config.playerValue(FlightOption.PHASE, player.getUUID())) {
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
        requireAccess(source);
        ServerPlayer player = source.getPlayerOrException();
        if (!canUseFeature(player, FlightPermission.SPEED)) {
            throw SPEED_DENIED.create();
        }
        if (!allowsDimension(player)) {
            throw DIMENSION_DENIED.create();
        }
        if (!players.containsKey(player.getUUID())) {
            throw NOT_ENABLED.create();
        }
        if (speed > config.maxSpeed()) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "This server limits flight speed to " + config.maxSpeed() + "x.")).create();
        }
        float flyingSpeed = VANILLA_SPEED * speed;
        player.setAttached(SAVED_FLIGHT_SPEED, flyingSpeed);
        player.getAbilities().setFlyingSpeed(flyingSpeed);
        player.onUpdateAbilities();
        source.sendSuccess(() -> Component.literal("Flying speed set to " + speed + "x!"), false);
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
            throw SAVE_FAILED.create();
        }
        tick(source.getServer());
        source.sendSuccess(() -> Component.literal("Maximum flight speed set to " + speed + "x."), true);
        return 1;
    }

    private int showDimension(CommandSourceStack source, ServerLevel level) {
        Identifier id = level.dimension().identifier();
        source.sendSuccess(() -> Component.literal("Server Flying in " + id + ": "
                + enabledText(config.allowsDimension(id))), false);
        return 1;
    }

    private int setDimensionAllowed(CommandSourceStack source, ServerLevel level, boolean allowed)
            throws CommandSyntaxException {
        Identifier id = level.dimension().identifier();
        try {
            config.setDimensionAllowed(id, allowed);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the Server Flying setting for {}", id, exception);
            throw SAVE_FAILED.create();
        }
        tick(source.getServer());
        source.sendSuccess(() -> Component.literal("Server Flying in " + id + ": " + enabledText(allowed)), true);
        return 1;
    }

    private int showStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        UUID id = player.getUUID();
        Abilities abilities = player.getAbilities();
        Float savedSpeed = player.getAttached(SAVED_FLIGHT_SPEED);
        String state = players.containsKey(id) ? (abilities.flying ? "flying" : "enabled (grounded)")
                : savedSpeed != null ? "paused" : "disabled";
        source.sendSuccess(() -> Component.literal("Server Flying: " + state
                + "\nSpeed: " + speedMultiplier(abilities.getFlyingSpeed()) + "x (server maximum "
                + config.maxSpeed() + "x)" + (savedSpeed == null ? "" : ", saved " + speedMultiplier(savedSpeed) + "x")
                + "\nDimension: " + player.level().dimension().identifier() + " ("
                + (allowsDimension(player) ? "allowed" : "disabled") + ")"
                + "\nFall damage: " + enabledText(config.fallDamage(id)) + " (" + config.fallDamageSource(id) + ")"
                + "\nPhasing: " + enabledText(config.playerValue(FlightOption.PHASE, id)) + " ("
                + config.source(FlightOption.PHASE, id) + "), " + (ServerFlying.isPhasing(player) ? "active" : "inactive")
                + "\nInstant stop: " + enabledText(config.playerValue(FlightOption.INSTANT_STOP, id)) + " ("
                + config.source(FlightOption.INSTANT_STOP, id) + "), "
                + (ServerFlying.isInstantStopActive(player) ? "active" : "inactive")
                + "\nSafe phase exit: " + enabledText(config.playerValue(FlightOption.SAFE_EXIT, id)) + " ("
                + config.source(FlightOption.SAFE_EXIT, id) + ")"
                + "\nPermissions: fly " + enabledText(canUse(player))
                + ", speed " + enabledText(canUseFeature(player, FlightPermission.SPEED))
                + ", phase " + enabledText(canUseFeature(player, FlightPermission.PHASE))), false);
        return 1;
    }

    private static float speedMultiplier(float speed) {
        return Math.round(speed / VANILLA_SPEED * 1000) / 1000.0f;
    }

    private static String enabledText(boolean value) {
        return value ? "enabled" : "disabled";
    }

    private int setPlayerFallDamage(CommandSourceStack source, Boolean enabled) throws CommandSyntaxException {
        requireAccess(source);
        if (config.forceFallDamage()) {
            throw FALL_DAMAGE_LOCKED.create();
        }
        UUID player = source.getPlayerOrException().getUUID();
        try {
            config.setPlayerFallDamage(player, enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save player fall damage setting for {}", player, exception);
            throw SAVE_FAILED.create();
        }
        String state = config.fallDamage(player) ? "enabled" : "disabled";
        source.sendSuccess(() -> Component.literal("Your Server Flying fall damage is " + state
                + (enabled == null ? " (following the server default)." : ".")), false);
        return 1;
    }

    private int setGlobalFallDamage(CommandSourceStack source, boolean enabled, boolean forced)
            throws CommandSyntaxException {
        if (!OPERATOR.test(source)) {
            throw OPERATORS_ONLY.create();
        }
        try {
            config.setGlobalFallDamage(enabled, forced);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save global fall damage setting", exception);
            throw SAVE_FAILED.create();
        }
        source.sendSuccess(() -> Component.literal("Global Server Flying fall damage is "
                + (enabled ? "enabled" : "disabled")
                + (forced ? " (locked for all players)." : " (players can override it).")), true);
        return 1;
    }

    private int setFlightOption(CommandSourceStack source, FlightOption option, Boolean enabled)
            throws CommandSyntaxException {
        requireAccess(source);
        if (config.isForced(option)) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "The server has locked Server Flying " + option.label + " for all players.")).create();
        }
        ServerPlayer player = source.getPlayerOrException();
        if (option == FlightOption.PHASE && !canUseFeature(player, FlightPermission.PHASE)) {
            throw PHASE_DENIED.create();
        }
        try {
            config.setPlayerValue(option, player.getUUID(), enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying {} setting for {}",
                    option.label, player.getUUID(), exception);
            throw SAVE_FAILED.create();
        }
        refreshFlightOptions(player);
        String state = config.playerValue(option, player.getUUID()) ? "enabled" : "disabled";
        source.sendSuccess(() -> Component.literal("Your Server Flying " + option.label + " is " + state
                + (enabled == null ? " (following the server setting)." : ".")), false);
        return 1;
    }

    private int setGlobalFlightOption(CommandSourceStack source, FlightOption option,
            boolean enabled, boolean forced) throws CommandSyntaxException {
        if (!OPERATOR.test(source)) {
            throw OPERATORS_ONLY.create();
        }
        try {
            config.setGlobalValue(option, enabled, forced);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the global Server Flying {} setting", option.label, exception);
            throw SAVE_FAILED.create();
        }
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            refreshFlightOptions(player);
        }
        source.sendSuccess(() -> Component.literal("Global Server Flying " + option.label + " is "
                + (enabled ? "enabled" : "disabled")
                + (forced ? " (locked for all players)." : " (players can override it).")), true);
        return 1;
    }

    boolean takesFallDamage(ServerPlayer player) {
        FlightState state = players.get(player.getUUID());
        return state != null && !state.allowedBefore() && state.gameMode() == player.gameMode()
                && !player.isCreative() && !player.isSpectator() && !player.getAbilities().flying
                && config.fallDamage(player.getUUID());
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
        if (config.playerValue(FlightOption.SAFE_EXIT, player.getUUID())) {
            PhaseExit.moveToSafety(player);
        }
    }

    private void refreshFlightOptions(ServerPlayer player) {
        UUID id = player.getUUID();
        boolean canFly = players.containsKey(id) && allowsDimension(player) && canUse(player);
        boolean phase = canFly && canUseFeature(player, FlightPermission.PHASE)
                && config.playerValue(FlightOption.PHASE, id);
        if (!phase && ServerFlying.isPhasing(player)) {
            moveToSafetyIfEnabled(player);
        }
        syncFlightOption(player, ServerFlying.ACTIVE_PHASE, phase);
        syncFlightOption(player, ServerFlying.ACTIVE_INSTANT_STOP,
                canFly && config.playerValue(FlightOption.INSTANT_STOP, id));
    }

    private static void syncFlightOption(ServerPlayer player, AttachmentType<Boolean> attachment, boolean enabled) {
        if (enabled != player.hasAttached(attachment)) {
            player.setAttached(attachment, enabled ? Boolean.TRUE : null);
        }
    }

    private int setOperatorsOnly(CommandSourceStack source, FlightPermission permission, boolean enabled)
            throws CommandSyntaxException {
        if (!OPERATOR.test(source)) {
            throw OPERATORS_ONLY.create();
        }
        try {
            config.setOperatorsOnly(permission, enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying configuration", exception);
            source.sendFailure(Component.literal("Could not save flight access settings. Check the server log."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        tick(server);
        if (permission == FlightPermission.FLY) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                server.getCommands().sendCommands(player);
            }
        }
        source.sendSuccess(() -> Component.literal("Operators only for " + permission.key + ": " + enabled), true);
        return 1;
    }

    void disable(ServerPlayer player) {
        player.removeAttached(SAVED_FLIGHT_SPEED);
        clearAbilities(player);
    }

    void leave(ServerPlayer player) {
        // Login rechecks the saved flight and can relocate a player who logged out inside a block.
        syncFlightOption(player, ServerFlying.ACTIVE_PHASE, false);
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
                player.sendSystemMessage(Component.literal("Server Flying paused in this dimension."));
            }
        } else if (!players.containsKey(player.getUUID())) {
            enable(player, savedSpeed, true);
            player.sendSystemMessage(Component.literal("Server Flying resumed."));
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
