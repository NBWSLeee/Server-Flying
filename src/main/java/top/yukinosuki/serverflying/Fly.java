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
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;

public final class Fly {
    private static final SimpleCommandExceptionType OPERATORS_ONLY = new SimpleCommandExceptionType(
            Component.literal("Flight is restricted to operators."));
    private static final SimpleCommandExceptionType NOT_ENABLED = new SimpleCommandExceptionType(
            Component.literal("Enable flight with /fly before setting its speed."));
    private static final SimpleCommandExceptionType SAVE_FAILED = new SimpleCommandExceptionType(
            Component.literal("Could not save Server Flying settings. Check the server log."));
    private static final SimpleCommandExceptionType FALL_DAMAGE_LOCKED = new SimpleCommandExceptionType(
            Component.literal("The server has locked Server Flying fall damage for all players."));
    private static final SimpleCommandExceptionType PHASE_LOCKED = new SimpleCommandExceptionType(
            Component.literal("The server has locked Server Flying phase mode for all players."));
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
                .requires(PermissionPredicates.custom(context -> !config.operatorsOnly()
                        || context.permissionLevel().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS), true))
                .executes(context -> toggleFly(context.getSource()))
                .then(Commands.argument("speed", FloatArgument.floatArg(0.1f, 100.0f))
                        .executes(context -> setFlySpeed(context.getSource(),
                                FloatArgument.getFloat(context, "speed"))))
                .then(fallDamageCommand())
                .then(phaseCommand())
                .then(Commands.literal("operatorsOnly")
                        .requires(OPERATOR)
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "Operators-only flight: " + config.operatorsOnly()), false);
                            return 1;
                        })
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> setOperatorsOnly(context.getSource(),
                                        BooleanArgument.getBool(context, "enabled"))))));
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

    private LiteralArgumentBuilder<CommandSourceStack> phaseCommand() {
        return Commands.literal("phase")
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    return setPlayerPhase(source, !config.phase(source.getPlayerOrException().getUUID()));
                })
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .executes(context -> setPlayerPhase(context.getSource(),
                                BooleanArgument.getBool(context, "enabled"))))
                .then(Commands.literal("default")
                        .executes(context -> setPlayerPhase(context.getSource(), null)))
                .then(Commands.literal("global").requires(OPERATOR)
                        .executes(context -> setGlobalPhase(context.getSource(),
                                !config.globalPhase(), config.forcePhase()))
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> setGlobalPhase(context.getSource(),
                                        BooleanArgument.getBool(context, "enabled"), config.forcePhase()))
                                .then(Commands.literal("force")
                                        .executes(context -> setGlobalPhase(context.getSource(),
                                                BooleanArgument.getBool(context, "enabled"), true))))
                        .then(Commands.literal("force")
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobalPhase(context.getSource(),
                                                config.globalPhase(), BooleanArgument.getBool(context, "locked"))))));
    }

    private boolean canUse(PermissionSet permissions) {
        return !config.operatorsOnly() || CommandPermissionLevels.LEVEL_GAMEMASTERS.check(permissions);
    }

    private void requireAccess(CommandSourceStack source) throws CommandSyntaxException {
        if (!canUse(source.permissions())) {
            throw OPERATORS_ONLY.create();
        }
    }

    private int toggleFly(CommandSourceStack source) throws CommandSyntaxException {
        requireAccess(source);
        ServerPlayer player = source.getPlayerOrException();
        if (players.containsKey(player.getUUID())) {
            disable(player);
            source.sendSuccess(() -> Component.literal("Flying disabled!"), false);
        } else {
            float speed = player.getAbilities().getFlyingSpeed();
            player.setAttached(SAVED_FLIGHT_SPEED, speed);
            enable(player, speed);
            source.sendSuccess(() -> Component.literal("Flying enabled!"), false);
        }
        return 1;
    }

    void restore(ServerPlayer player) {
        Float speed = player.getAttached(SAVED_FLIGHT_SPEED);
        if (speed == null) {
            return;
        }
        if (canUse(player.permissions())) {
            enable(player, speed);
        } else {
            player.removeAttached(SAVED_FLIGHT_SPEED);
        }
    }

    private void enable(ServerPlayer player, float speed) {
        Abilities abilities = player.getAbilities();
        players.put(player.getUUID(), new FlightState(player.gameMode(), abilities.mayfly, abilities.getFlyingSpeed()));
        abilities.mayfly = true;
        abilities.flying = true;
        abilities.setFlyingSpeed(speed);
        player.resetFallDistance();
        refreshPhase(player);
        player.onUpdateAbilities();
    }

    void afterGameModeChange(ServerPlayer player, boolean wasFlying) {
        UUID id = player.getUUID();
        FlightState previous = players.get(id);
        if (previous == null) {
            return;
        }
        if (!canUse(player.permissions())) {
            disable(player);
            return;
        }
        Abilities abilities = player.getAbilities();
        players.put(id, new FlightState(player.gameMode(), abilities.mayfly, previous.speedBefore()));
        abilities.mayfly = true;
        abilities.flying = wasFlying || player.isSpectator();
        abilities.setFlyingSpeed(player.getAttachedOrThrow(SAVED_FLIGHT_SPEED));
        refreshPhase(player);
    }

    private int setFlySpeed(CommandSourceStack source, float speed) throws CommandSyntaxException {
        requireAccess(source);
        ServerPlayer player = source.getPlayerOrException();
        if (!players.containsKey(player.getUUID())) {
            throw NOT_ENABLED.create();
        }
        // User-facing values are multiples of vanilla's default flight speed.
        float flyingSpeed = 0.05f * speed;
        player.setAttached(SAVED_FLIGHT_SPEED, flyingSpeed);
        player.getAbilities().setFlyingSpeed(flyingSpeed);
        player.onUpdateAbilities();
        source.sendSuccess(() -> Component.literal("Flying speed set to " + speed + "x!"), false);
        return 1;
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

    private int setPlayerPhase(CommandSourceStack source, Boolean enabled) throws CommandSyntaxException {
        requireAccess(source);
        if (config.forcePhase()) {
            throw PHASE_LOCKED.create();
        }
        ServerPlayer player = source.getPlayerOrException();
        try {
            config.setPlayerPhase(player.getUUID(), enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying phase setting for {}", player.getUUID(), exception);
            throw SAVE_FAILED.create();
        }
        refreshPhase(player);
        String state = config.phase(player.getUUID()) ? "enabled" : "disabled";
        source.sendSuccess(() -> Component.literal("Your Server Flying phase mode is " + state
                + (enabled == null ? " (following the server setting)." : ".")), false);
        return 1;
    }

    private int setGlobalPhase(CommandSourceStack source, boolean enabled, boolean forced)
            throws CommandSyntaxException {
        if (!OPERATOR.test(source)) {
            throw OPERATORS_ONLY.create();
        }
        try {
            config.setGlobalPhase(enabled, forced);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save the global Server Flying phase setting", exception);
            throw SAVE_FAILED.create();
        }
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            refreshPhase(player);
        }
        source.sendSuccess(() -> Component.literal("Global Server Flying phase mode is "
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

    boolean shouldBypassMovementChecks(ServerPlayer player) {
        return config.bypassMovementChecks() && players.containsKey(player.getUUID())
                && player.getAbilities().flying;
    }

    private void refreshPhase(ServerPlayer player) {
        UUID id = player.getUUID();
        boolean enabled = players.containsKey(id) && canUse(player.permissions()) && config.phase(id);
        if (enabled != player.hasAttached(ServerFlying.ACTIVE_PHASE)) {
            player.setAttached(ServerFlying.ACTIVE_PHASE, enabled ? Boolean.TRUE : null);
        }
    }

    private int setOperatorsOnly(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        if (!OPERATOR.test(source)) {
            throw OPERATORS_ONLY.create();
        }
        try {
            config.setOperatorsOnly(enabled);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not save Server Flying configuration", exception);
            source.sendFailure(Component.literal("Could not save flight access settings. Check the server log."));
            return 0;
        }
        MinecraftServer server = source.getServer();
        tick(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(player);
        }
        source.sendSuccess(() -> Component.literal(enabled
                ? "Flight is now restricted to operators."
                : "Flight is now available to everyone."), true);
        return 1;
    }

    void disable(ServerPlayer player) {
        player.removeAttached(SAVED_FLIGHT_SPEED);
        clearAbilities(player);
    }

    void leave(ServerPlayer player) {
        if (players.containsKey(player.getUUID()) && !canUse(player.permissions())) {
            player.removeAttached(SAVED_FLIGHT_SPEED);
        }
        clearAbilities(player);
    }

    private void clearAbilities(ServerPlayer player) {
        FlightState previous = players.remove(player.getUUID());
        refreshPhase(player);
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
            if (players.containsKey(player.getUUID()) && !canUse(player.permissions())) {
                disable(player);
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
