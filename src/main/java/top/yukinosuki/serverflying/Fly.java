package top.yukinosuki.serverflying;

import static top.yukinosuki.serverflying.Messages.error;
import static top.yukinosuki.serverflying.Messages.message;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import top.yukinosuki.serverflying.FlyConfig.FlightGrant;
import top.yukinosuki.serverflying.FlyConfig.FlightOption;
import top.yukinosuki.serverflying.FlyConfig.FlightPermission;
import top.yukinosuki.serverflying.FlyConfig.SpeedAxis;
import top.yukinosuki.serverflying.mixin.CommandSourceStackAccessor;

public final class Fly {
    private static final Pattern GRANT_DURATION = Pattern.compile("([1-9][0-9]{0,6})([smhd])");
    private static final Pattern PRESET_NAME = Pattern.compile("[a-zA-Z0-9_-]{1,24}");
    private static final Pattern GROUP_NAME = Pattern.compile("[a-zA-Z0-9_-]{1,24}");
    private static final long MAX_GRANT_SECONDS = 30 * 24 * 60 * 60;
    private static final int SLOW_FALL_TICKS = 30 * 20;
    private static final float VANILLA_SPEED = 0.05f;
    private static final List<FlightPermission> INDEPENDENT_PERMISSIONS = Arrays.stream(FlightPermission.values())
            .filter(permission -> permission.defaultLevel > 0).toList();
    private static final AttachmentType<Float> SAVED_FLIGHT_SPEED = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath("serverflying", "flight"), Codec.FLOAT.fieldOf("speed").codec());
    private final Map<UUID, FlightState> players = new HashMap<>();
    private final FlyConfig config;
    private final AuditLog audit;
    private final Map<UUID, Integer> grantWarnings = new HashMap<>();
    private final Set<UUID> actionBarVisible = new HashSet<>();

    Fly(FlyConfig config, AuditLog audit) {
        this.config = config;
        this.audit = audit;
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("fly")
                .requires(PermissionPredicates.custom(context -> canUse(context)
                        || INDEPENDENT_PERMISSIONS.stream().anyMatch(permission -> canUseFeature(context, permission)), true))
                .executes(context -> setOwnFlight(context.getSource(), null))
                .then(Commands.argument("enabled", BooleanArgument.bool())
                        .requires(PermissionPredicates.custom(this::canUse, true))
                        .executes(context -> setOwnFlight(context.getSource(),
                                BooleanArgument.getBool(context, "enabled"))))
                .then(speedCommand())
                .then(Commands.literal("status")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.STATUS), true))
                        .executes(context -> showStatus(context.getSource())))
                .then(languageCommand())
                .then(maxSpeedCommand())
                .then(Commands.literal("dimension").requires(requirePermission(FlightPermission.DIMENSION))
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(context -> showDimension(context.getSource(),
                                        DimensionArgument.getDimension(context, "dimension")))
                                .then(Commands.argument("allowed", BooleanArgument.bool())
                                        .executes(context -> setDimensionAllowed(context.getSource(),
                                                DimensionArgument.getDimension(context, "dimension"),
                                                BooleanArgument.getBool(context, "allowed"))))))
                .then(playerCommand())
                .then(groupCommand())
                .then(Commands.literal("reload").requires(requirePermission(FlightPermission.RELOAD))
                        .executes(context -> reloadConfig(context.getSource())))
                .then(Commands.literal("actionBar")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.ACTION_BAR), true))
                        .executes(context -> showActionBar(context.getSource()))
                        .then(Commands.argument("enabled", BooleanArgument.bool())
                                .executes(context -> setActionBar(context.getSource(), BooleanArgument.getBool(context, "enabled")))))
                .then(flightOptionCommand(FlightOption.FALL_DAMAGE))
                .then(flightOptionCommand(FlightOption.NOCLIP))
                .then(flightOptionCommand(FlightOption.TRANSLUCENT_VIEW))
                .then(flightOptionCommand(FlightOption.INSTANT_STOP))
                .then(flightOptionCommand(FlightOption.SAFE_EXIT))
                .then(permissionCommand()));
    }

    // Horizontal speed allows up to 100x; vertical speed allows up to 10x. A single "/fly speed <value>" that
    // sets both axes at once is bounded by the narrower range so the value is always valid for both.
    private static final float COMBINED_MIN_SPEED = Math.max(FlyConfig.MIN_SPEED, FlyConfig.MIN_VERTICAL_SPEED_MULTIPLIER);
    private static final float COMBINED_MAX_SPEED = Math.min(FlyConfig.DEFAULT_MAX_SPEED, FlyConfig.MAX_VERTICAL_SPEED_MULTIPLIER);

    private LiteralArgumentBuilder<CommandSourceStack> speedCommand() {
        return Commands.literal("speed")
                .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.SPEED)
                        || canUsePersonal(context, FlightPermission.VERTICAL_SPEED)
                        || canUseFeature(context, FlightPermission.SPEED_GLOBAL) || canUseFeature(context, FlightPermission.SPEED_FORCE)
                        || canUseFeature(context, FlightPermission.VERTICAL_SPEED_GLOBAL)
                        || canUseFeature(context, FlightPermission.VERTICAL_SPEED_FORCE), true))
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    ServerPlayer player = source.getPlayerOrException();
                    source.sendSuccess(() -> speedStatus(player), false);
                    return 1;
                })
                .then(Commands.argument("multiplier", FloatArgument.floatArg(COMBINED_MIN_SPEED, COMBINED_MAX_SPEED))
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.SPEED)
                                && canUsePersonal(context, FlightPermission.VERTICAL_SPEED), true))
                        .executes(context -> setSpeedBothPersonal(context.getSource(),
                                FloatArgument.getFloat(context, "multiplier"))))
                .then(Commands.literal("default")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, FlightPermission.SPEED)
                                && canUsePersonal(context, FlightPermission.VERTICAL_SPEED), true))
                        .executes(context -> setSpeedBothPersonal(context.getSource(), null)))
                .then(Commands.literal("global")
                        .requires(PermissionPredicates.custom(context ->
                                (canUseFeature(context, FlightPermission.SPEED_GLOBAL) || canUseFeature(context, FlightPermission.SPEED_FORCE))
                                        && (canUseFeature(context, FlightPermission.VERTICAL_SPEED_GLOBAL)
                                                || canUseFeature(context, FlightPermission.VERTICAL_SPEED_FORCE)), true))
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> message("speed.both_global",
                                    config.globalSpeedValue(SpeedAxis.HORIZONTAL), lockedText(config.isSpeedForced(SpeedAxis.HORIZONTAL)),
                                    config.globalSpeedValue(SpeedAxis.VERTICAL), lockedText(config.isSpeedForced(SpeedAxis.VERTICAL))),
                                    false);
                            return 1;
                        })
                        .then(Commands.argument("value", FloatArgument.floatArg(COMBINED_MIN_SPEED, COMBINED_MAX_SPEED))
                                .executes(context -> setGlobalSpeedBoth(context.getSource(),
                                        FloatArgument.getFloat(context, "value"), null))
                                .then(Commands.literal("force")
                                        .requires(PermissionPredicates.custom(context ->
                                                canUseFeature(context, FlightPermission.SPEED_GLOBAL)
                                                        && canUseFeature(context, FlightPermission.SPEED_FORCE)
                                                        && canUseFeature(context, FlightPermission.VERTICAL_SPEED_GLOBAL)
                                                        && canUseFeature(context, FlightPermission.VERTICAL_SPEED_FORCE), true))
                                        .executes(context -> setGlobalSpeedBoth(context.getSource(),
                                                FloatArgument.getFloat(context, "value"), true))))
                        .then(Commands.literal("force")
                                .requires(PermissionPredicates.custom(context ->
                                        canUseFeature(context, FlightPermission.SPEED_FORCE)
                                                && canUseFeature(context, FlightPermission.VERTICAL_SPEED_FORCE), true))
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobalSpeedBoth(context.getSource(), null,
                                                BooleanArgument.getBool(context, "locked"))))))
                .then(axisSpeedCommand(SpeedAxis.HORIZONTAL, "horizontal"))
                .then(axisSpeedCommand(SpeedAxis.VERTICAL, "vertical"))
                .then(presetCommand());
    }

    private LiteralArgumentBuilder<CommandSourceStack> axisSpeedCommand(SpeedAxis axis, String literal) {
        return Commands.literal(literal)
                .requires(PermissionPredicates.custom(context -> canUsePersonal(context, axis.permission)
                        || canUseFeature(context, axis.globalPermission) || canUseFeature(context, axis.forcePermission), true))
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    requireAccess(source, axis.permission);
                    UUID player = source.getPlayerOrException().getUUID();
                    source.sendSuccess(() -> message("speed.current", speedLabel(axis), config.playerSpeedValue(axis, player),
                            message(config.speedSource(axis, player))), false);
                    return 1;
                })
                .then(Commands.argument("multiplier", FloatArgument.floatArg(axis.min, axis.max))
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, axis.permission), true))
                        .executes(context -> setSpeedAxisPersonal(axis, context.getSource(),
                                FloatArgument.getFloat(context, "multiplier"))))
                .then(Commands.literal("default")
                        .requires(PermissionPredicates.custom(context -> canUsePersonal(context, axis.permission), true))
                        .executes(context -> setSpeedAxisPersonal(axis, context.getSource(), null)))
                .then(Commands.literal("global")
                        .requires(PermissionPredicates.custom(context -> canUseFeature(context, axis.globalPermission)
                                || canUseFeature(context, axis.forcePermission), true))
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> globalSpeedAxisMessage(axis,
                                    config.globalSpeedValue(axis), config.isSpeedForced(axis)), false);
                            return 1;
                        })
                        .then(Commands.argument("value", FloatArgument.floatArg(axis.min, axis.max))
                                .executes(context -> changeGlobalSpeedAxisValue(context.getSource(), axis,
                                        FloatArgument.getFloat(context, "value"), config.isSpeedForced(axis)))
                                .then(Commands.literal("force")
                                        .requires(PermissionPredicates.custom(context -> canUseFeature(context, axis.globalPermission)
                                                && canUseFeature(context, axis.forcePermission), true))
                                        .executes(context -> setGlobalSpeedAxis(context.getSource(), axis,
                                                FloatArgument.getFloat(context, "value"), true))))
                        .then(Commands.literal("force").requires(requirePermission(axis.forcePermission))
                                .then(Commands.argument("locked", BooleanArgument.bool())
                                        .executes(context -> setGlobalSpeedAxis(context.getSource(), axis,
                                                config.globalSpeedValue(axis), BooleanArgument.getBool(context, "locked"))))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> maxSpeedCommand() {
        return Commands.literal("maxSpeed")
                .requires(PermissionPredicates.custom(context -> canUseFeature(context, FlightPermission.MAX_SPEED)
                        || canUseFeature(context, FlightPermission.DIMENSION_SPEED), true))
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    requireFeature(source, FlightPermission.MAX_SPEED);
                    source.sendSuccess(() -> message("speed.maximum", config.maxSpeed()), false);
                    return 1;
                })
                .then(Commands.literal("default").requires(requirePermission(FlightPermission.MAX_SPEED))
                        .executes(context -> setMaxSpeed(context.getSource(), FlyConfig.DEFAULT_MAX_SPEED)))
                .then(Commands.argument("limit", FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                        .requires(requirePermission(FlightPermission.MAX_SPEED))
                        .executes(context -> setMaxSpeed(context.getSource(), FloatArgument.getFloat(context, "limit"))))
                .then(Commands.literal("dimension").requires(requirePermission(FlightPermission.DIMENSION_SPEED))
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(context -> dimensionSpeed(context, null, false))
                                .then(Commands.literal("default").executes(context -> dimensionSpeed(context, null, true)))
                                .then(Commands.argument("limit", FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                                        .executes(context -> dimensionSpeed(context, FloatArgument.getFloat(context, "limit"), true)))));
    }

    private int dimensionSpeed(CommandContext<CommandSourceStack> context, Float limit, boolean change)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Identifier dimension = DimensionArgument.getDimension(context, "dimension").dimension().identifier();
        if (change) {
            saveSetting(() -> config.setDimensionMaxSpeed(dimension, limit));
            tick(source.getServer());
        }
        source.sendSuccess(() -> dimensionSpeedMessage(dimension), change);
        return 1;
    }

    private Component dimensionSpeedMessage(Identifier dimension) {
        Float configured = config.dimensionMaxSpeed(dimension);
        return configured == null
                ? message("dimension.speed_default", dimension.toString(), config.maxSpeed())
                : message("dimension.speed", dimension.toString(), configured, config.effectiveMaxSpeed(dimension));
    }

    private LiteralArgumentBuilder<CommandSourceStack> playerCommand() {
        var manage = requirePermission(FlightPermission.PLAYER);
        return Commands.literal("player")
                .requires(PermissionPredicates.custom(context -> canUseFeature(context, FlightPermission.PLAYER)
                        || canUseFeature(context, FlightPermission.GRANT), true))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> {
                            CommandSourceStack source = context.getSource();
                            requireFeature(source, FlightPermission.PLAYER);
                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                            source.sendSuccess(() -> status(target, true), false);
                            return 1;
                        })
                        .then(Commands.argument("enabled", BooleanArgument.bool()).requires(manage)
                                .executes(context -> setTargetFlight(context,
                                        BooleanArgument.getBool(context, "enabled"))))
                        .then(grantCommand()));
    }

    private LiteralArgumentBuilder<CommandSourceStack> groupCommand() {
        var manage = requirePermission(FlightPermission.GROUP);
        return Commands.literal("group").requires(manage)
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(context -> createGroup(context.getSource(), StringArgument.getString(context, "name")))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(context -> deleteGroup(context.getSource(), StringArgument.getString(context, "name")))))
                .then(Commands.literal("add")
                        .then(Commands.argument("name", StringArgument.word())
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> setGroupMember(context, true)))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("name", StringArgument.word())
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> setGroupMember(context, false)))))
                .then(Commands.literal("list")
                        .executes(context -> listGroups(context.getSource()))
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(context -> listGroupMembers(context.getSource(),
                                        StringArgument.getString(context, "name")))))
                .then(Commands.literal("whitelist")
                        .executes(context -> showGroupMode(context.getSource(), true))
                        .then(Commands.literal("off").executes(context -> setGroupMode(context.getSource(), true, null)))
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(context -> setGroupMode(context.getSource(), true,
                                        StringArgument.getString(context, "name")))))
                .then(Commands.literal("blacklist")
                        .executes(context -> showGroupMode(context.getSource(), false))
                        .then(Commands.literal("off").executes(context -> setGroupMode(context.getSource(), false, null)))
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(context -> setGroupMode(context.getSource(), false,
                                        StringArgument.getString(context, "name")))));
    }

    private int createGroup(CommandSourceStack source, String name) throws CommandSyntaxException {
        checkGroupName(name);
        if (config.groupExists(name)) {
            throw error("group_exists", name);
        }
        saveSetting(() -> config.createGroup(name), "Could not create the Server Flying group {}", name);
        source.sendSuccess(() -> message("group.created", name), true);
        audit.record(source, "created flight group " + name);
        return 1;
    }

    private int deleteGroup(CommandSourceStack source, String name) throws CommandSyntaxException {
        requireGroup(name);
        saveSetting(() -> config.deleteGroup(name), "Could not delete the Server Flying group {}", name);
        tick(source.getServer());
        source.sendSuccess(() -> message("group.deleted", name), true);
        audit.record(source, "deleted flight group " + name);
        return 1;
    }

    private int setGroupMember(CommandContext<CommandSourceStack> context, boolean member) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String name = StringArgument.getString(context, "name");
        requireGroup(name);
        ServerPlayer target = EntityArgument.getPlayer(context, "player");
        boolean already = config.groupMembers(name).contains(target.getUUID());
        if (member == already) {
            throw error(member ? "group_already_member" : "group_not_member", target.getDisplayName(), name);
        }
        saveSetting(() -> config.setGroupMember(name, target.getUUID(), member),
                "Could not update the Server Flying group {}", name);
        tick(source.getServer());
        source.sendSuccess(() -> message(member ? "group.added" : "group.removed", target.getDisplayName(), name), true);
        audit.record(source, (member ? "added " : "removed ") + target.getGameProfile().name() + " "
                + (member ? "to" : "from") + " flight group " + name);
        return 1;
    }

    private int listGroups(CommandSourceStack source) {
        Set<String> names = config.groupNames();
        if (names.isEmpty()) {
            source.sendSuccess(() -> message("group.list_empty"), false);
            return 1;
        }
        for (String name : names) {
            int count = config.groupMembers(name).size();
            source.sendSuccess(() -> message("group.list_entry", name, count), false);
        }
        return 1;
    }

    private int listGroupMembers(CommandSourceStack source, String name) throws CommandSyntaxException {
        requireGroup(name);
        Set<UUID> members = config.groupMembers(name);
        if (members.isEmpty()) {
            source.sendSuccess(() -> message("group.members_empty", name), false);
            return 1;
        }
        String joined = members.stream().map(UUID::toString).collect(Collectors.joining(", "));
        source.sendSuccess(() -> message("group.members_entry", name, joined), false);
        return 1;
    }

    private void requireGroup(String name) throws CommandSyntaxException {
        if (!config.groupExists(name)) {
            throw error("group_missing", name);
        }
    }

    private static void checkGroupName(String name) throws CommandSyntaxException {
        if (!GROUP_NAME.matcher(name).matches()) {
            throw error("group_name");
        }
    }

    private int showGroupMode(CommandSourceStack source, boolean whitelist) {
        String name = whitelist ? config.whitelistGroup() : config.blacklistGroup();
        source.sendSuccess(() -> message(whitelist ? "group.whitelist_status" : "group.blacklist_status",
                name == null ? message("state.disabled") : name), false);
        return 1;
    }

    private int setGroupMode(CommandSourceStack source, boolean whitelist, String name) throws CommandSyntaxException {
        if (name != null) {
            requireGroup(name);
        }
        saveSetting(() -> {
            if (whitelist) {
                config.setWhitelistGroup(name);
            } else {
                config.setBlacklistGroup(name);
            }
        }, "Could not save the Server Flying {} group", whitelist ? "whitelist" : "blacklist");
        tick(source.getServer());
        source.sendSuccess(() -> message(name == null
                ? (whitelist ? "group.whitelist_cleared" : "group.blacklist_cleared")
                : (whitelist ? "group.whitelist_set" : "group.blacklist_set"), name), true);
        audit.record(source, "set the flight " + (whitelist ? "whitelist" : "blacklist") + " to "
                + (name == null ? "off" : name));
        return 1;
    }

    private int reloadConfig(CommandSourceStack source) {
        try {
            config.reload();
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not reload the Server Flying configuration", exception);
            source.sendFailure(message("error.reload_failed"));
            return 0;
        }
        MinecraftServer server = source.getServer();
        tick(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(player);
        }
        source.sendSuccess(() -> message("reload.done"), true);
        audit.record(source, "reloaded the Server Flying configuration from disk");
        return 1;
    }

    private int setTargetFlight(CommandContext<CommandSourceStack> context, boolean enabled)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer target = EntityArgument.getPlayer(context, "player");
        boolean previous = target.hasAttached(SAVED_FLIGHT_SPEED);
        if (enabled) {
            if (!canUse(target)) {
                throw error("player_denied", target.getDisplayName());
            }
            startFlight(target, false);
        } else {
            disable(target);
        }
        if (target != source.getPlayer() && previous != enabled && !source.isSilent()) {
            target.sendSystemMessage(message(enabled ? "flight.enabled" : "flight.disabled"));
        }
        source.sendSuccess(() -> message("player.changed", target.getDisplayName(), enabledText(enabled)), false);
        return 1;
    }

    private LiteralArgumentBuilder<CommandSourceStack> grantCommand() {
        return Commands.literal("grant").requires(requirePermission(FlightPermission.GRANT))
                .executes(this::showGrant)
                .then(Commands.literal("revoke").executes(this::revokeGrant))
                .then(Commands.argument("duration", StringArgument.word())
                        .executes(context -> grantFlight(context, false))
                        .then(Commands.literal("slowFall").executes(context -> grantFlight(context, true))));
    }

    private int grantFlight(CommandContext<CommandSourceStack> context, boolean slowFall) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "player");
        if (!target.checkPermission(FlightPermission.FLY.node, Boolean.TRUE)) {
            throw error("player_denied", target.getDisplayName());
        }
        long seconds = parseDuration(StringArgument.getString(context, "duration"));
        FlightGrant grant = new FlightGrant(System.currentTimeMillis() + seconds * 1000, slowFall);
        saveSetting(() -> config.setFlightGrant(target.getUUID(), grant));
        grantWarnings.remove(target.getUUID());
        refreshCommands(target);
        CommandSourceStack source = context.getSource();
        if (source.getPlayer() != target && !source.isSilent()) {
            target.sendSystemMessage(message("grant.received", seconds));
        }
        source.sendSuccess(() -> message("grant.changed", target.getDisplayName(), seconds), false);
        return 1;
    }

    private static long parseDuration(String duration) throws CommandSyntaxException {
        var match = GRANT_DURATION.matcher(duration);
        if (!match.matches()) {
            throw error("grant_duration");
        }
        long seconds = Long.parseLong(match.group(1)) * switch (match.group(2)) {
            case "m" -> 60;
            case "h" -> 3600;
            case "d" -> 86400;
            default -> 1;
        };
        if (seconds > MAX_GRANT_SECONDS) {
            throw error("grant_duration");
        }
        return seconds;
    }

    private int showGrant(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "player");
        long now = System.currentTimeMillis();
        FlightGrant grant = activeGrant(target.getUUID(), now);
        context.getSource().sendSuccess(() -> grant == null ? message("grant.none", target.getDisplayName())
                : message("grant.status", target.getDisplayName(), grant.secondsLeft(now), enabledText(grant.slowFall())), false);
        return 1;
    }

    private int revokeGrant(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "player");
        FlightGrant grant = config.flightGrant(target.getUUID());
        if (grant == null) {
            return showGrant(context);
        }
        saveSetting(() -> config.setFlightGrant(target.getUUID(), null));
        endGrant(target, grant, false);
        context.getSource().sendSuccess(() -> message("grant.revoked_target", target.getDisplayName()), false);
        return 1;
    }

    private FlightGrant activeGrant(UUID id, long now) {
        FlightGrant grant = config.flightGrant(id);
        return grant != null && grant.active(now) ? grant : null;
    }

    private void updateGrant(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        FlightGrant grant = config.flightGrant(id);
        if (grant == null) {
            return;
        }
        if (!grant.active(now)) {
            try {
                config.removeExpiredGrant(id);
            } catch (IOException exception) {
                ServerFlying.LOGGER.error("Could not remove the expired flight grant for {}", id, exception);
            }
            endGrant(player, grant, true);
        } else {
            long seconds = grant.secondsLeft(now);
            int threshold = seconds <= 10 ? 10 : seconds <= 60 ? 60 : 0;
            if (threshold != 0 && threshold != grantWarnings.getOrDefault(id, 0)) {
                grantWarnings.put(id, threshold);
                player.sendSystemMessage(message("grant.warning", seconds));
            }
        }
    }

    private void endGrant(ServerPlayer player, FlightGrant grant, boolean expired) {
        grantWarnings.remove(player.getUUID());
        if (!canUseFeature(player, FlightPermission.FLY) && player.hasAttached(SAVED_FLIGHT_SPEED)) {
            if (!players.containsKey(player.getUUID())) {
                moveToSafetyIfEnabled(player);
            }
            disable(player);
            if (grant.slowFall() && !player.getAbilities().mayfly && !player.onGround()) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS));
            }
        }
        refreshCommands(player);
        player.sendSystemMessage(message(expired ? "grant.expired" : "grant.revoked"));
    }

    private static void refreshCommands(ServerPlayer player) {
        player.level().getServer().getCommands().sendCommands(player);
    }

    private LiteralArgumentBuilder<CommandSourceStack> presetCommand() {
        return Commands.literal("preset").requires(requirePermission(FlightPermission.PRESET))
                .then(Commands.literal("list").executes(this::listPresets))
                .then(Commands.literal("save").then(Commands.argument("name", StringArgument.word())
                        .then(Commands.argument("speed", FloatArgument.floatArg(FlyConfig.MIN_SPEED, FlyConfig.DEFAULT_MAX_SPEED))
                                .executes(this::savePreset))))
                .then(Commands.literal("use").then(Commands.argument("name", StringArgument.word())
                        .executes(context -> changePreset(context, false))))
                .then(Commands.literal("remove").then(Commands.argument("name", StringArgument.word())
                        .executes(context -> changePreset(context, true))));
    }

    private void requirePresetAccess(CommandSourceStack source) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.PRESET);
        requireFeature(source, FlightPermission.SPEED);
    }

    private int listPresets(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        requirePresetAccess(source);
        Map<String, Float> presets = config.presets(source.getPlayerOrException().getUUID());
        source.sendSuccess(() -> {
            if (presets.isEmpty()) {
                return message("preset.empty");
            }
            MutableComponent result = Component.empty();
            presets.forEach((name, speed) -> {
                if (!result.getSiblings().isEmpty()) {
                    result.append("\n");
                }
                result.append(message("preset.entry", name, speed));
            });
            return result;
        }, false);
        return 1;
    }

    private int savePreset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        requirePresetAccess(source);
        UUID id = source.getPlayerOrException().getUUID();
        String name = StringArgument.getString(context, "name");
        if (!PRESET_NAME.matcher(name).matches()) {
            throw error("preset_name");
        }
        Map<String, Float> presets = config.presets(id);
        if (presets.size() >= FlyConfig.MAX_PRESETS && !presets.containsKey(name)) {
            throw error("preset_limit", FlyConfig.MAX_PRESETS);
        }
        float speed = FloatArgument.getFloat(context, "speed");
        saveSetting(() -> config.setPreset(id, name, speed));
        source.sendSuccess(() -> message("preset.saved", name, speed), false);
        return 1;
    }

    private int changePreset(CommandContext<CommandSourceStack> context, boolean remove) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        requirePresetAccess(source);
        ServerPlayer player = source.getPlayerOrException();
        UUID id = player.getUUID();
        String name = StringArgument.getString(context, "name");
        Float speed = config.presets(id).get(name);
        if (speed == null) {
            throw error("preset_missing", name);
        }
        if (remove) {
            saveSetting(() -> config.setPreset(id, name, null));
            source.sendSuccess(() -> message("preset.removed", name), false);
        } else {
            if (!allowsDimension(player)) {
                throw error("dimension_denied");
            }
            if (!players.containsKey(id)) {
                throw error("enable_flight");
            }
            applySpeed(player, speed);
            source.sendSuccess(() -> message("preset.applied", name, speedMultiplier(player.getAbilities().getFlyingSpeed())), false);
        }
        return 1;
    }

    private int showActionBar(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        source.sendSuccess(() -> message("action_bar.setting", enabledText(config.actionBar(player.getUUID()))), false);
        return 1;
    }

    private int setActionBar(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.ACTION_BAR);
        ServerPlayer player = source.getPlayerOrException();
        saveSetting(() -> config.setActionBar(player.getUUID(), enabled));
        updateActionBar(player, System.currentTimeMillis());
        return showActionBar(source);
    }

    private void updateActionBar(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        FlightGrant grant = activeGrant(id, now);
        if (config.actionBar(id) && canUsePersonal(player, FlightPermission.ACTION_BAR)
                && (player.hasAttached(SAVED_FLIGHT_SPEED) || grant != null)) {
            Component state = message(player.hasAttached(SAVED_FLIGHT_SPEED) && !allowsDimension(player)
                    ? "action_bar.dimension_paused" : "state." + flightState(player));
            MutableComponent text = Component.empty().append(message("action_bar.status", state,
                    speedMultiplier(player.getAbilities().getFlyingSpeed())));
            if (grant != null) {
                text.append(message("action_bar.remaining", grant.secondsLeft(now)));
            }
            player.sendOverlayMessage(text);
            actionBarVisible.add(id);
        } else if (actionBarVisible.remove(id)) {
            player.sendOverlayMessage(Component.empty());
        }
    }

    private static void saveSetting(ConfigChange change) throws CommandSyntaxException {
        saveSetting(change, "Could not save a Server Flying setting");
    }

    private static void saveSetting(ConfigChange change, String logMessage, Object... logArguments)
            throws CommandSyntaxException {
        try {
            change.save();
        } catch (IOException exception) {
            Object[] arguments = Arrays.copyOf(logArguments, logArguments.length + 1);
            arguments[logArguments.length] = exception;
            ServerFlying.LOGGER.error(logMessage, arguments);
            throw error("save_failed");
        }
    }

    @FunctionalInterface
    private interface ConfigChange {
        void save() throws IOException;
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
        UUID player = server ? null : source.getPlayerOrException().getUUID();
        saveSetting(() -> {
            if (server) {
                config.setServerLanguage(language);
            } else {
                config.setPlayerLanguage(player, language);
            }
        }, "Could not save the Server Flying language preference");
        if (server) {
            audit.record(source, "set the Server Flying console language to " + (language == null ? "default" : language));
        }
        return showLanguage(source, server);
    }

    private LiteralArgumentBuilder<CommandSourceStack> permissionCommand() {
        var list = Commands.literal("list").requires(requirePermission(FlightPermission.LIST))
                .executes(context -> listPermissions(context.getSource()));
        var set = Commands.literal("set").requires(requirePermission(FlightPermission.MANAGE));
        for (FlightPermission permission : FlightPermission.values()) {
            list.then(Commands.literal(permission.key).executes(context -> {
                context.getSource().sendSuccess(() -> permissionLevelText(permission.key, config.permissionLevel(permission)), false);
                return 1;
            }));
            set.then(Commands.literal(permission.key)
                    .then(Commands.argument("level", IntegerArgument.integer(0, 4))
                            .executes(context -> setPermissionLevel(context.getSource(), permission,
                                    IntegerArgument.getInteger(context, "level")))));
        }
        return Commands.literal("permissions")
                .requires(PermissionPredicates.custom(context -> canUseFeature(context, FlightPermission.MANAGE)
                        || canUseFeature(context, FlightPermission.LIST), true))
                .then(list)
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
        return message("permission.minimum_level", permissionName(key), level);
    }

    private static Component permissionName(String key) {
        if (key.endsWith("Global")) {
            return message("permission.suffix.global", permissionName(key.substring(0, key.length() - "Global".length())));
        }
        if (key.endsWith("Force")) {
            return message("permission.suffix.force", permissionName(key.substring(0, key.length() - "Force".length())));
        }
        return message(Arrays.stream(FlightOption.values()).anyMatch(option -> option.key.equals(key))
                ? "option." + key : "permission." + key);
    }

    private LiteralArgumentBuilder<CommandSourceStack> flightOptionCommand(FlightOption option) {
        return settingCommand(option.key, option.permission, option.globalPermission, option.forcePermission,
                "option." + option.key, player -> config.playerValue(option, player), player -> config.source(option, player),
                () -> config.globalValue(option), () -> config.isForced(option),
                (source, enabled) -> setFlightOption(source, option, enabled),
                (source, enabled, forced) -> setGlobalFlightOption(source, option, enabled, forced));
    }

    private LiteralArgumentBuilder<CommandSourceStack> settingCommand(String key, FlightPermission personalPermission,
            FlightPermission globalPermission, FlightPermission forcePermission, String optionKey,
            Predicate<UUID> playerValue, Function<UUID, String> playerSettingSource, BooleanSupplier globalValue,
            BooleanSupplier forced, PersonalSetting setPersonal, GlobalSetting setGlobal) {
        return Commands.literal(key)
                .requires(PermissionPredicates.custom(context -> canUsePersonal(context, personalPermission)
                        || canUseFeature(context, globalPermission) || canUseFeature(context, forcePermission), true))
                .executes(context -> {
                    CommandSourceStack source = context.getSource();
                    requireAccess(source, personalPermission);
                    UUID player = source.getPlayerOrException().getUUID();
                    source.sendSuccess(() -> message("setting.current", message(optionKey),
                            enabledText(playerValue.test(player)), message(playerSettingSource.apply(player))), false);
                    return 1;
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
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> globalSettingMessage(optionKey,
                                    globalValue.getAsBoolean(), forced.getAsBoolean()), false);
                            return 1;
                        })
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
        if (!passesGroupAccess(owner)) {
            return false;
        }
        if (canUseFeature(owner, FlightPermission.FLY)) {
            return true;
        }
        PermissionContext context = owner.getPermissionContext();
        return context.type() == PermissionContext.Type.PLAYER
                && activeGrant(context.uuid(), System.currentTimeMillis()) != null
                && owner.checkPermission(FlightPermission.FLY.node, Boolean.TRUE);
    }

    /** A player on the active blacklist group, or absent from the active whitelist group, cannot fly. */
    private boolean passesGroupAccess(PermissionContextOwner owner) {
        PermissionContext context = owner.getPermissionContext();
        if (context.type() != PermissionContext.Type.PLAYER) {
            return true;
        }
        UUID id = context.uuid();
        String blacklist = config.blacklistGroup();
        if (blacklist != null && config.groupMembers(blacklist).contains(id)) {
            return false;
        }
        String whitelist = config.whitelistGroup();
        return whitelist == null || config.groupMembers(whitelist).contains(id);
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
        if (!canUse(source)) {
            if (!passesGroupAccess(source)) {
                throw error("group_denied");
            }
            requireFeature(source, FlightPermission.FLY);
        }
        if (permission != FlightPermission.FLY) {
            requireFeature(source, permission);
        }
    }

    private boolean allowsDimension(ServerPlayer player) {
        return config.allowsDimension(player.level().dimension().identifier());
    }

    private int setOwnFlight(CommandSourceStack source, Boolean value) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.FLY);
        ServerPlayer player = source.getPlayerOrException();
        boolean enabled = value == null ? !player.hasAttached(SAVED_FLIGHT_SPEED) : value;
        if (enabled) {
            startFlight(player, true);
        } else {
            disable(player);
        }
        source.sendSuccess(() -> message(enabled ? "flight.enabled" : "flight.disabled"), false);
        return 1;
    }

    private void startFlight(ServerPlayer player, boolean takeOff) throws CommandSyntaxException {
        if (!allowsDimension(player)) {
            throw error("dimension_denied");
        }
        if (!player.hasAttached(SAVED_FLIGHT_SPEED)) {
            float speed = VANILLA_SPEED * config.playerSpeedValue(SpeedAxis.HORIZONTAL, player.getUUID());
            player.setAttached(SAVED_FLIGHT_SPEED, speed);
            enable(player, speed, takeOff || player.getAbilities().flying);
        }
    }

    void restore(ServerPlayer player) {
        updateGrant(player, System.currentTimeMillis());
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

    private void applySpeed(ServerPlayer player, float multiplier) {
        float speed = VANILLA_SPEED * multiplier;
        player.setAttached(SAVED_FLIGHT_SPEED, speed);
        player.getAbilities().setFlyingSpeed(effectiveSpeed(player, speed));
        player.onUpdateAbilities();
    }

    private void applyPersonalSpeedIfFlying(ServerPlayer player, SpeedAxis axis) {
        if (axis == SpeedAxis.HORIZONTAL && player.hasAttached(SAVED_FLIGHT_SPEED)) {
            applySpeed(player, config.playerSpeedValue(SpeedAxis.HORIZONTAL, player.getUUID()));
        }
    }

    private float speedLimit(ServerPlayer player) {
        return config.effectiveMaxSpeed(player.level().dimension().identifier());
    }

    private float effectiveSpeed(ServerPlayer player, float savedSpeed) {
        float requestedSpeed = config.isSpeedForced(SpeedAxis.HORIZONTAL)
                ? VANILLA_SPEED * config.globalSpeedValue(SpeedAxis.HORIZONTAL) : savedSpeed;
        float permittedSpeed = canUseFeature(player, FlightPermission.SPEED) ? requestedSpeed : VANILLA_SPEED;
        return Math.clamp(permittedSpeed, VANILLA_SPEED * FlyConfig.MIN_SPEED, VANILLA_SPEED * speedLimit(player));
    }

    private int setMaxSpeed(CommandSourceStack source, float speed) throws CommandSyntaxException {
        saveSetting(() -> config.setMaxSpeed(speed), "Could not save the maximum flight speed");
        tick(source.getServer());
        source.sendSuccess(() -> message("speed.maximum_set", speed), true);
        audit.record(source, "set the maximum flight speed to " + speed + "x");
        return 1;
    }

    private int setSpeedAxisPersonal(SpeedAxis axis, CommandSourceStack source, Float value) throws CommandSyntaxException {
        requireAccess(source, axis.permission);
        ServerPlayer player = source.getPlayerOrException();
        if (!players.containsKey(player.getUUID())) {
            throw error("enable_flight");
        }
        if (config.isSpeedForced(axis)) {
            throw error("setting_locked", speedLabel(axis));
        }
        if (axis == SpeedAxis.HORIZONTAL && value != null) {
            float limit = speedLimit(player);
            if (value > limit) {
                throw error("speed_limit", limit);
            }
        }
        saveSetting(() -> config.setPlayerSpeedValue(axis, player.getUUID(), value),
                "Could not save the {} speed for {}", axis.key, player.getUUID());
        applyPersonalSpeedIfFlying(player, axis);
        float resolved = config.playerSpeedValue(axis, player.getUUID());
        source.sendSuccess(() -> message(value == null ? "speed.personal_default" : "speed.personal",
                speedLabel(axis), resolved), false);
        return 1;
    }

    private int setSpeedBothPersonal(CommandSourceStack source, Float value) throws CommandSyntaxException {
        requireAccess(source, FlightPermission.SPEED);
        requireAccess(source, FlightPermission.VERTICAL_SPEED);
        ServerPlayer player = source.getPlayerOrException();
        if (!players.containsKey(player.getUUID())) {
            throw error("enable_flight");
        }
        for (SpeedAxis axis : SpeedAxis.values()) {
            if (config.isSpeedForced(axis)) {
                throw error("setting_locked", speedLabel(axis));
            }
        }
        if (value != null) {
            float limit = speedLimit(player);
            if (value > limit) {
                throw error("speed_limit", limit);
            }
        }
        UUID id = player.getUUID();
        saveSetting(() -> {
            config.setPlayerSpeedValue(SpeedAxis.HORIZONTAL, id, value);
            config.setPlayerSpeedValue(SpeedAxis.VERTICAL, id, value);
        }, "Could not save the flight speed for {}", id);
        applyPersonalSpeedIfFlying(player, SpeedAxis.HORIZONTAL);
        source.sendSuccess(() -> message(value == null ? "speed.personal_default_both" : "speed.personal_both",
                config.playerSpeedValue(SpeedAxis.HORIZONTAL, id), config.playerSpeedValue(SpeedAxis.VERTICAL, id)), false);
        return 1;
    }

    private static Component globalSpeedAxisMessage(SpeedAxis axis, float value, boolean forced) {
        return message(forced ? "speed.global_locked" : "speed.global", speedLabel(axis), value);
    }

    private int changeGlobalSpeedAxisValue(CommandSourceStack source, SpeedAxis axis, float value, boolean forced)
            throws CommandSyntaxException {
        requireFeature(source, axis.globalPermission);
        if (forced && !canUseFeature(source, axis.forcePermission)) {
            throw error("setting_locked", speedLabel(axis));
        }
        return setGlobalSpeedAxis(source, axis, value, forced);
    }

    private int setGlobalSpeedAxis(CommandSourceStack source, SpeedAxis axis, float value, boolean forced)
            throws CommandSyntaxException {
        saveSetting(() -> config.setGlobalSpeedValue(axis, value, forced), "Could not save the global {} speed", axis.key);
        refreshGlobalSpeed(source.getServer(), axis);
        announceGlobalSpeedAxis(source, axis, value, forced);
        audit.record(source, "set the global " + axis.key + " to " + value + "x" + (forced ? " (locked)" : ""));
        return 1;
    }

    private int setGlobalSpeedBoth(CommandSourceStack source, Float value, Boolean forced) throws CommandSyntaxException {
        requireFeature(source, FlightPermission.SPEED_GLOBAL);
        requireFeature(source, FlightPermission.VERTICAL_SPEED_GLOBAL);
        boolean horizontalForced = forced != null ? forced : config.isSpeedForced(SpeedAxis.HORIZONTAL);
        boolean verticalForced = forced != null ? forced : config.isSpeedForced(SpeedAxis.VERTICAL);
        if ((horizontalForced && !canUseFeature(source, FlightPermission.SPEED_FORCE))
                || (verticalForced && !canUseFeature(source, FlightPermission.VERTICAL_SPEED_FORCE))) {
            throw error("setting_locked", message("speed.both"));
        }
        float horizontalValue = value != null ? value : config.globalSpeedValue(SpeedAxis.HORIZONTAL);
        float verticalValue = value != null ? value : config.globalSpeedValue(SpeedAxis.VERTICAL);
        saveSetting(() -> {
            config.setGlobalSpeedValue(SpeedAxis.HORIZONTAL, horizontalValue, horizontalForced);
            config.setGlobalSpeedValue(SpeedAxis.VERTICAL, verticalValue, verticalForced);
        }, "Could not save the global flight speed settings");
        refreshGlobalSpeed(source.getServer(), SpeedAxis.HORIZONTAL);
        tick(source.getServer());
        announceGlobalSpeedBoth(source, horizontalValue, verticalValue, horizontalForced, verticalForced);
        audit.record(source, "set the global flight speed to " + horizontalValue + "x horizontal / " + verticalValue
                + "x vertical" + ((horizontalForced || verticalForced) ? " (locked)" : ""));
        return 1;
    }

    private void refreshGlobalSpeed(MinecraftServer server, SpeedAxis axis) {
        if (axis == SpeedAxis.HORIZONTAL) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.hasAttached(SAVED_FLIGHT_SPEED)) {
                    applySpeed(player, config.playerSpeedValue(SpeedAxis.HORIZONTAL, player.getUUID()));
                }
            }
        }
        tick(server);
    }

    private static Component speedLabel(SpeedAxis axis) {
        return message(axis == SpeedAxis.HORIZONTAL ? "speed.axis.horizontal" : "speed.axis.vertical");
    }

    private static Component lockedText(boolean forced) {
        return message(forced ? "state.locked" : "state.unlocked");
    }

    private static void announceGlobalSpeedAxis(CommandSourceStack source, SpeedAxis axis, float value, boolean forced) {
        announceGlobalMessage(source, globalSpeedAxisMessage(axis, value, forced));
    }

    private static void announceGlobalSpeedBoth(CommandSourceStack source, float horizontalValue, float verticalValue,
            boolean horizontalForced, boolean verticalForced) {
        announceGlobalMessage(source, message("speed.both_global", horizontalValue, lockedText(horizontalForced),
                verticalValue, lockedText(verticalForced)));
    }

    private int showDimension(CommandSourceStack source, ServerLevel level) {
        Identifier id = level.dimension().identifier();
        source.sendSuccess(() -> message("dimension.setting", id.toString(), enabledText(config.allowsDimension(id))), false);
        return 1;
    }

    private int setDimensionAllowed(CommandSourceStack source, ServerLevel level, boolean allowed)
            throws CommandSyntaxException {
        Identifier id = level.dimension().identifier();
        saveSetting(() -> config.setDimensionAllowed(id, allowed), "Could not save the Server Flying setting for {}", id);
        tick(source.getServer());
        source.sendSuccess(() -> message("dimension.setting", id.toString(), enabledText(allowed)), true);
        audit.record(source, (allowed ? "allowed" : "disallowed") + " flight in dimension " + id);
        return 1;
    }

    private int showStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        source.sendSuccess(() -> status(player, false), false);
        return 1;
    }

    private String flightState(ServerPlayer player) {
        if (players.containsKey(player.getUUID())) {
            return player.getAbilities().flying ? "flying" : "grounded";
        }
        return player.hasAttached(SAVED_FLIGHT_SPEED) ? "paused" : "disabled";
    }

    private Component speedStatus(ServerPlayer player) {
        Float savedSpeed = player.getAttached(SAVED_FLIGHT_SPEED);
        float currentSpeed = speedMultiplier(player.getAbilities().getFlyingSpeed());
        Identifier dimension = player.level().dimension().identifier();
        MutableComponent speed = (savedSpeed == null
                ? message("status.speed", currentSpeed, config.maxSpeed())
                : message("status.speed_saved", currentSpeed, config.maxSpeed(), speedMultiplier(savedSpeed))).copy();
        if (config.dimensionMaxSpeed(dimension) != null) {
            speed.append("\n").append(dimensionSpeedMessage(dimension));
        }
        UUID id = player.getUUID();
        speed.append("\n").append(message("status.speed_vertical", config.playerSpeedValue(SpeedAxis.VERTICAL, id),
                message(config.speedSource(SpeedAxis.VERTICAL, id))));
        return speed;
    }

    private Component status(ServerPlayer player, boolean showName) {
        UUID id = player.getUUID();
        Identifier dimension = player.level().dimension().identifier();
        Component state = message("state." + flightState(player));
        MutableComponent result = Component.empty()
                .append(showName ? message("player.status", player.getDisplayName(), state)
                        : message("status.flight", state)).append("\n")
                .append(speedStatus(player)).append("\n")
                .append(message("status.dimension", dimension.toString(),
                        message(allowsDimension(player) ? "state.allowed" : "state.disabled"))).append("\n")
                .append(message("status.fall_damage", enabledText(fallDamageEnabled(player)),
                        message(canUseFeature(player, FlightPermission.FALL_DAMAGE)
                                ? config.source(FlightOption.FALL_DAMAGE, id)
                                : settingSource(config.isForced(FlightOption.FALL_DAMAGE))))).append("\n")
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
                        enabledText(canUseFeature(player, FlightPermission.NOCLIP))));
        long now = System.currentTimeMillis();
        FlightGrant grant = activeGrant(id, now);
        if (grant != null) {
            result.append("\n").append(message("grant.remaining", grant.secondsLeft(now)));
        }
        return result;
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

    private int setFlightOption(CommandSourceStack source, FlightOption option, Boolean enabled)
            throws CommandSyntaxException {
        requireAccess(source, option.permission);
        if (config.isForced(option)) {
            throw error("setting_locked", message("option." + option.key));
        }
        ServerPlayer player = source.getPlayerOrException();
        saveSetting(() -> config.setPlayerValue(option, player.getUUID(), enabled),
                "Could not save Server Flying {} setting for {}", option.label, player.getUUID());
        refreshFlightOptions(player);
        source.sendSuccess(() -> message(enabled == null ? "setting.personal_default" : "setting.personal",
                message("option." + option.key), enabledText(config.playerValue(option, player.getUUID()))), false);
        return 1;
    }

    private int setGlobalFlightOption(CommandSourceStack source, FlightOption option,
            boolean enabled, boolean forced) throws CommandSyntaxException {
        saveSetting(() -> config.setGlobalValue(option, enabled, forced),
                "Could not save the global Server Flying {} setting", option.label);
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            refreshFlightOptions(player);
        }
        announceGlobalSetting(source, "option." + option.key, enabled, forced);
        audit.record(source, "set the global " + option.label + " option to " + enabled + (forced ? " (locked)" : ""));
        return 1;
    }

    private static Component globalSettingMessage(String optionKey, boolean enabled, boolean forced) {
        return message(forced ? "setting.global_locked" : "setting.global", message(optionKey), enabledText(enabled));
    }

    private static void announceGlobalSetting(CommandSourceStack source, String optionKey, boolean enabled, boolean forced) {
        announceGlobalMessage(source, globalSettingMessage(optionKey, enabled, forced));
    }

    private static void announceGlobalMessage(CommandSourceStack source, Component announcement) {
        if (source.isSilent()) {
            return;
        }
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
                ? config.playerValue(FlightOption.FALL_DAMAGE, player.getUUID()) : config.globalValue(FlightOption.FALL_DAMAGE);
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
        // that speed, scaled by the independent vertical speed multiplier. Divide by the fraction of velocity
        // lost per tick to bound sustained flight on both axes.
        double horizontalSpeed = 2.0 * approvedSpeed / (1.0 - 0.91f);
        double verticalSpeed = 3.0 * approvedSpeed * config.playerSpeedValue(SpeedAxis.VERTICAL, player.getUUID()) / (1.0 - 0.6);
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
        audit.record(source, "set the minimum OP level for " + permission.key + " to " + level);
        return 1;
    }

    void disable(ServerPlayer player) {
        player.removeAttached(SAVED_FLIGHT_SPEED);
        clearAbilities(player);
    }

    void leave(ServerPlayer player) {
        // Login rechecks the saved flight and can relocate a player who logged out inside a block.
        grantWarnings.remove(player.getUUID());
        actionBarVisible.remove(player.getUUID());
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
        long now = System.currentTimeMillis();
        boolean refreshHud = server.getTickCount() % 20 == 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            updateGrant(player, now);
            reconcileFlight(player);
            if (refreshHud) {
                updateActionBar(player, now);
            }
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
