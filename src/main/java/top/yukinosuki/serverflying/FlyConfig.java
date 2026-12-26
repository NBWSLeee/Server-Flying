package top.yukinosuki.serverflying;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;

final class FlyConfig {
    static final float MIN_SPEED = 0.1f;
    static final float DEFAULT_MAX_SPEED = 100.0f;
    static final int MAX_PRESETS = 16;
    static final float MIN_VERTICAL_SPEED_MULTIPLIER = 0.1f;
    static final float MAX_VERTICAL_SPEED_MULTIPLIER = 10.0f;
    static final float DEFAULT_VERTICAL_SPEED_MULTIPLIER = 1.0f;
    private static final String DIMENSION_SPEED_PREFIX = "dimensionMaxSpeed.";
    private static final String GRANT_PREFIX = "flightGrant.";
    private static final String PRESET_PREFIX = "speedPreset.";
    private static final String ACTION_BAR_PREFIX = "actionBar.";
    private static final String MAX_SPEED = "maxSpeed";
    private static final String VERTICAL_SPEED_MULTIPLIER = "verticalSpeedMultiplier";
    private static final String DISABLED_DIMENSIONS = "disabledDimensions";
    private static final String SERVER_LANGUAGE = "language.server";
    private static final String PLAYER_LANGUAGE_PREFIX = "language.player.";
    private static final String GROUP_LIST = "group.list";
    private static final String GROUP_MEMBERS_PREFIX = "group.members.";
    private static final String GROUP_WHITELIST = "group.whitelist";
    private static final String GROUP_BLACKLIST = "group.blacklist";
    private final Path path;
    private Properties properties = new Properties();
    private float maxSpeed = DEFAULT_MAX_SPEED;
    private Set<String> disabledDimensions = Set.of();

    FlyConfig(Path path) throws IOException {
        this.path = path;
        load();
    }

    /** Re-reads the settings file from disk, replacing the in-memory configuration. Used by /fly reload. */
    void reload() throws IOException {
        load();
    }

    private void load() throws IOException {
        Properties loaded = new Properties();
        boolean exists = Files.exists(path);
        if (exists) {
            try (Reader reader = Files.newBufferedReader(path)) {
                loaded.load(reader);
            }
            loaded.remove("bypassMovementChecks");
            for (String key : loaded.stringPropertyNames()) {
                if (key.startsWith(ACTION_BAR_PREFIX)
                        || Arrays.stream(FlightOption.values()).anyMatch(option -> option.matches(key))) {
                    String value = loaded.getProperty(key).trim();
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                        throw new IOException(key + " must be true or false in " + path);
                    }
                    loaded.setProperty(key, value);
                } else if (Arrays.stream(SpeedAxis.values()).anyMatch(axis -> axis.lockKey.equals(key))) {
                    String value = loaded.getProperty(key).trim();
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                        throw new IOException(key + " must be true or false in " + path);
                    }
                    loaded.setProperty(key, value);
                }
            }
        }
        float loadedMaxSpeed;
        Set<String> loadedDisabledDimensions;
        try {
            for (FlightPermission permission : FlightPermission.values()) {
                String value = loaded.getProperty(permission.configKey);
                if (value != null) {
                    int level = Integer.parseInt(value.trim());
                    checkPermissionLevel(permission, level);
                    loaded.setProperty(permission.configKey, Integer.toString(level));
                }
            }
            loadedMaxSpeed = parseSpeed(MAX_SPEED, loaded.getProperty(MAX_SPEED, Float.toString(DEFAULT_MAX_SPEED)).trim());
            for (SpeedAxis axis : SpeedAxis.values()) {
                for (String key : loaded.stringPropertyNames()) {
                    if (axis.matches(key) && !key.equals(axis.lockKey)) {
                        loaded.setProperty(key, Float.toString(axis.parse(loaded.getProperty(key).trim())));
                    }
                }
            }
            for (String key : loaded.stringPropertyNames()) {
                String value = loaded.getProperty(key).trim();
                if (key.startsWith(DIMENSION_SPEED_PREFIX) || key.startsWith(PRESET_PREFIX)) {
                    loaded.setProperty(key, Float.toString(parseSpeed(key, value)));
                } else if (key.startsWith(GRANT_PREFIX)) {
                    FlightGrant grant = FlightGrant.parse(value);
                    loaded.setProperty(key, grant.encode());
                } else if (key.startsWith(GROUP_MEMBERS_PREFIX)) {
                    for (String member : value.split(",", -1)) {
                        if (!member.isBlank()) {
                            UUID.fromString(member.trim());
                        }
                    }
                }
            }
            Set<String> dimensions = new TreeSet<>();
            for (String entry : loaded.getProperty(DISABLED_DIMENSIONS, "").split(",")) {
                if (entry.isBlank()) {
                    continue;
                }
                Identifier dimension = Identifier.tryParse(entry.trim());
                if (dimension == null) {
                    throw new IllegalArgumentException("Invalid dimension ID: " + entry.trim());
                }
                dimensions.add(dimension.toString());
            }
            loadedDisabledDimensions = Set.copyOf(dimensions);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid flight settings in " + path + ": " + exception.getMessage(), exception);
        }
        properties = loaded;
        maxSpeed = loadedMaxSpeed;
        disabledDimensions = loadedDisabledDimensions;
        if (!exists) {
            save(loaded);
        }
    }

    int permissionLevel(FlightPermission permission) {
        String value = properties.getProperty(permission.configKey);
        return value == null ? permission.defaultLevel : Integer.parseInt(value);
    }

    void setPermissionLevel(FlightPermission permission, int level) throws IOException {
        checkPermissionLevel(permission, level);
        save(permission.configKey, Integer.toString(level));
    }

    private static void checkPermissionLevel(FlightPermission permission, int level) {
        if (level < 0 || level > 4) {
            throw new IllegalArgumentException(permission.configKey + " must be an OP level from 0 to 4");
        }
    }

    String serverLanguage() {
        return properties.getProperty(SERVER_LANGUAGE);
    }

    void setServerLanguage(String language) throws IOException {
        save(SERVER_LANGUAGE, language);
    }

    String playerLanguage(UUID player) {
        return properties.getProperty(PLAYER_LANGUAGE_PREFIX + player);
    }

    void setPlayerLanguage(UUID player, String language) throws IOException {
        save(PLAYER_LANGUAGE_PREFIX + player, language);
    }

    float maxSpeed() {
        return maxSpeed;
    }

    void setMaxSpeed(float value) throws IOException {
        save(MAX_SPEED, Float.toString(value));
        maxSpeed = value;
    }

    Float dimensionMaxSpeed(Identifier dimension) {
        String value = properties.getProperty(DIMENSION_SPEED_PREFIX + dimension);
        return value == null ? null : Float.valueOf(value);
    }

    float effectiveMaxSpeed(Identifier dimension) {
        Float limit = dimensionMaxSpeed(dimension);
        return limit == null ? maxSpeed : Math.min(maxSpeed, limit);
    }

    void setDimensionMaxSpeed(Identifier dimension, Float value) throws IOException {
        save(DIMENSION_SPEED_PREFIX + dimension, value == null ? null : value.toString());
    }

    FlightGrant flightGrant(UUID player) {
        String value = properties.getProperty(GRANT_PREFIX + player);
        return value == null ? null : FlightGrant.parse(value);
    }

    void setFlightGrant(UUID player, FlightGrant grant) throws IOException {
        save(GRANT_PREFIX + player, grant == null ? null : grant.encode());
    }

    void removeExpiredGrant(UUID player) throws IOException {
        try {
            setFlightGrant(player, null);
        } finally {
            // An expired grant must stop affecting this session even if the disk is temporarily unavailable.
            properties.remove(GRANT_PREFIX + player);
        }
    }

    private static String presetPrefix(UUID player) {
        return PRESET_PREFIX + player + ".";
    }

    Map<String, Float> presets(UUID player) {
        String prefix = presetPrefix(player);
        Map<String, Float> presets = new TreeMap<>();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith(prefix)) {
                presets.put(key.substring(prefix.length()), Float.valueOf(properties.getProperty(key)));
            }
        }
        return presets;
    }

    void setPreset(UUID player, String name, Float speed) throws IOException {
        save(presetPrefix(player) + name, speed == null ? null : speed.toString());
    }

    boolean actionBar(UUID player) {
        return Boolean.parseBoolean(properties.getProperty(ACTION_BAR_PREFIX + player));
    }

    void setActionBar(UUID player, boolean enabled) throws IOException {
        save(ACTION_BAR_PREFIX + player, enabled ? "true" : null);
    }

    private static float parseSpeed(String key, String value) {
        float speed = Float.parseFloat(value);
        if (!(speed >= MIN_SPEED && speed <= DEFAULT_MAX_SPEED)) {
            throw new IllegalArgumentException(key + " must be between 0.1 and 100");
        }
        return speed;
    }

    boolean allowsDimension(Identifier dimension) {
        return !disabledDimensions.contains(dimension.toString());
    }

    void setDimensionAllowed(Identifier dimension, boolean allowed) throws IOException {
        Set<String> updated = new TreeSet<>(disabledDimensions);
        if (allowed) {
            updated.remove(dimension.toString());
        } else {
            updated.add(dimension.toString());
        }
        save(DISABLED_DIMENSIONS, String.join(",", updated));
        disabledDimensions = Set.copyOf(updated);
    }

    boolean globalValue(FlightOption option) {
        return Boolean.parseBoolean(properties.getProperty(option.key, Boolean.toString(option.defaultValue)));
    }

    boolean isForced(FlightOption option) {
        return Boolean.parseBoolean(properties.getProperty(option.lockKey));
    }

    boolean playerValue(FlightOption option, UUID player) {
        String override = properties.getProperty(option.playerKey(player));
        return isForced(option) || override == null ? globalValue(option) : Boolean.parseBoolean(override);
    }

    String source(FlightOption option, UUID player) {
        return settingSource(isForced(option), option.playerKey(player));
    }

    private String settingSource(boolean forced, String playerKey) {
        if (forced) {
            return "setting.source.locked";
        }
        return properties.containsKey(playerKey) ? "setting.source.personal" : "setting.source.global";
    }

    void setGlobalValue(FlightOption option, boolean enabled, boolean forced) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        updated.setProperty(option.key, Boolean.toString(enabled));
        updated.setProperty(option.lockKey, Boolean.toString(forced));
        save(updated);
    }

    void setPlayerValue(FlightOption option, UUID player, Boolean enabled) throws IOException {
        save(option.playerKey(player), enabled == null ? null : enabled.toString());
    }

    float globalSpeedValue(SpeedAxis axis) {
        String value = properties.getProperty(axis.key);
        return value == null ? axis.defaultValue : Float.parseFloat(value);
    }

    boolean isSpeedForced(SpeedAxis axis) {
        return Boolean.parseBoolean(properties.getProperty(axis.lockKey));
    }

    float playerSpeedValue(SpeedAxis axis, UUID player) {
        String override = properties.getProperty(axis.playerKey(player));
        return isSpeedForced(axis) || override == null ? globalSpeedValue(axis) : Float.parseFloat(override);
    }

    String speedSource(SpeedAxis axis, UUID player) {
        return settingSource(isSpeedForced(axis), axis.playerKey(player));
    }

    void setGlobalSpeedValue(SpeedAxis axis, float value, boolean forced) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        updated.setProperty(axis.key, Float.toString(axis.parse(Float.toString(value))));
        updated.setProperty(axis.lockKey, Boolean.toString(forced));
        save(updated);
    }

    void setPlayerSpeedValue(SpeedAxis axis, UUID player, Float value) throws IOException {
        save(axis.playerKey(player), value == null ? null : Float.toString(axis.parse(value.toString())));
    }

    // --- Flight access groups (whitelist/blacklist) ---

    Set<String> groupNames() {
        Set<String> names = new TreeSet<>();
        for (String entry : properties.getProperty(GROUP_LIST, "").split(",")) {
            if (!entry.isBlank()) {
                names.add(entry.trim());
            }
        }
        return names;
    }

    boolean groupExists(String name) {
        return groupNames().contains(name);
    }

    void createGroup(String name) throws IOException {
        Set<String> names = new TreeSet<>(groupNames());
        if (names.add(name)) {
            save(GROUP_LIST, String.join(",", names));
        }
    }

    void deleteGroup(String name) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        Set<String> names = new TreeSet<>(groupNames());
        names.remove(name);
        if (names.isEmpty()) {
            updated.remove(GROUP_LIST);
        } else {
            updated.setProperty(GROUP_LIST, String.join(",", names));
        }
        updated.remove(GROUP_MEMBERS_PREFIX + name);
        if (name.equals(updated.getProperty(GROUP_WHITELIST))) {
            updated.remove(GROUP_WHITELIST);
        }
        if (name.equals(updated.getProperty(GROUP_BLACKLIST))) {
            updated.remove(GROUP_BLACKLIST);
        }
        save(updated);
    }

    Set<UUID> groupMembers(String name) {
        Set<UUID> members = new TreeSet<>();
        for (String entry : properties.getProperty(GROUP_MEMBERS_PREFIX + name, "").split(",")) {
            if (!entry.isBlank()) {
                members.add(UUID.fromString(entry.trim()));
            }
        }
        return members;
    }

    void setGroupMember(String name, UUID player, boolean member) throws IOException {
        Set<UUID> members = new TreeSet<>(groupMembers(name));
        if (member) {
            members.add(player);
        } else {
            members.remove(player);
        }
        save(GROUP_MEMBERS_PREFIX + name, members.isEmpty() ? null
                : members.stream().map(UUID::toString).collect(Collectors.joining(",")));
    }

    String whitelistGroup() {
        return properties.getProperty(GROUP_WHITELIST);
    }

    String blacklistGroup() {
        return properties.getProperty(GROUP_BLACKLIST);
    }

    void setWhitelistGroup(String name) throws IOException {
        save(GROUP_WHITELIST, name);
    }

    void setBlacklistGroup(String name) throws IOException {
        save(GROUP_BLACKLIST, name);
    }

    private void save(String key, String value) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        if (value == null) {
            updated.remove(key);
        } else {
            updated.setProperty(key, value);
        }
        save(updated);
    }

    private void save(Properties updated) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "serverflying-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                updated.store(writer, """
                        Server Flying settings.
                        maxSpeed is a multiplier (0.1 to 100). verticalSpeedMultiplier scales ascend/descend speed
                        independently of maxSpeed (0.1 to 10, default 1). disabledDimensions is a comma-separated
                        list of dimension IDs. permissions.<feature>.level sets the minimum OP level (0 to 4).
                        group.list is a comma-separated list of flight access groups; group.members.<name> holds a
                        group's member UUIDs; group.whitelist/group.blacklist name the group (if any) used to
                        restrict flight access. Use /fly permissions list to see the current settings. Safe noclip
                        exit defaults to true.
                        """.stripTrailing());
            }
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
            properties = updated;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    record FlightGrant(long expiresAt, boolean slowFall) {
        private static FlightGrant parse(String value) {
            String[] parts = value.split(",", -1);
            if (parts.length != 2 || (!parts[1].equals("true") && !parts[1].equals("false"))) {
                throw new IllegalArgumentException("Expected a flight grant expiry and a slow falling flag");
            }
            return new FlightGrant(Long.parseLong(parts[0]), Boolean.parseBoolean(parts[1]));
        }

        private String encode() {
            return expiresAt + "," + slowFall;
        }

        boolean active(long now) {
            return now < expiresAt;
        }

        long secondsLeft(long now) {
            return Math.ceilDiv(expiresAt - now, 1000L);
        }
    }

    enum FlightPermission {
        FLY("fly", 0),
        SPEED("speed", 0),
        STATUS("status", 0),
        LANGUAGE("language", 0),
        FALL_DAMAGE("fallDamage", 0),
        NOCLIP("noclip", 0),
        TRANSLUCENT_VIEW("translucentView", 0),
        INSTANT_STOP("instantStop", 0),
        SAFE_EXIT("safeExit", 0),
        PRESET("preset", 0),
        ACTION_BAR("actionBar", 0),
        MAX_SPEED("maxSpeed", 2),
        VERTICAL_SPEED("verticalSpeed", 0),
        SPEED_GLOBAL("speedGlobal", 2),
        SPEED_FORCE("speedForce", 2),
        VERTICAL_SPEED_GLOBAL("verticalSpeedGlobal", 2),
        VERTICAL_SPEED_FORCE("verticalSpeedForce", 2),
        DIMENSION("dimension", 2),
        DIMENSION_SPEED("dimensionSpeed", 2),
        PLAYER("player", 2),
        GRANT("grant", 2),
        GROUP("group", 2),
        SERVER_LANGUAGE("serverLanguage", 2),
        FALL_DAMAGE_GLOBAL("fallDamageGlobal", 2),
        FALL_DAMAGE_FORCE("fallDamageForce", 2),
        NOCLIP_GLOBAL("noclipGlobal", 2),
        NOCLIP_FORCE("noclipForce", 2),
        TRANSLUCENT_VIEW_GLOBAL("translucentViewGlobal", 2),
        TRANSLUCENT_VIEW_FORCE("translucentViewForce", 2),
        INSTANT_STOP_GLOBAL("instantStopGlobal", 2),
        INSTANT_STOP_FORCE("instantStopForce", 2),
        SAFE_EXIT_GLOBAL("safeExitGlobal", 2),
        SAFE_EXIT_FORCE("safeExitForce", 2),
        LIST("list", 2),
        MANAGE("manage", 2),
        RELOAD("reload", 4);

        final String key;
        final PermissionNode<Boolean> node;
        final int defaultLevel;
        private final String configKey;

        FlightPermission(String key, int defaultLevel) {
            this.key = key;
            this.defaultLevel = defaultLevel;
            this.node = PermissionNode.of("serverflying", key.toLowerCase(Locale.ROOT));
            this.configKey = "permissions." + key + ".level";
        }
    }

    enum FlightOption {
        FALL_DAMAGE(FlightPermission.FALL_DAMAGE, FlightPermission.FALL_DAMAGE_GLOBAL, FlightPermission.FALL_DAMAGE_FORCE,
                "forceFallDamage", "fall damage", false),
        NOCLIP(FlightPermission.NOCLIP, FlightPermission.NOCLIP_GLOBAL, FlightPermission.NOCLIP_FORCE,
                "forceNoclip", "noclip", false),
        TRANSLUCENT_VIEW(FlightPermission.TRANSLUCENT_VIEW, FlightPermission.TRANSLUCENT_VIEW_GLOBAL,
                FlightPermission.TRANSLUCENT_VIEW_FORCE, "forceTranslucentView", "translucent view", false),
        INSTANT_STOP(FlightPermission.INSTANT_STOP, FlightPermission.INSTANT_STOP_GLOBAL,
                FlightPermission.INSTANT_STOP_FORCE, "forceInstantStop", "instant stop", false),
        SAFE_EXIT(FlightPermission.SAFE_EXIT, FlightPermission.SAFE_EXIT_GLOBAL, FlightPermission.SAFE_EXIT_FORCE,
                "forceSafeExit", "safe noclip exit", true);

        final String key;
        final String label;
        final FlightPermission permission;
        final FlightPermission globalPermission;
        final FlightPermission forcePermission;
        private final String lockKey;
        private final String playerPrefix;
        private final boolean defaultValue;

        FlightOption(FlightPermission permission, FlightPermission globalPermission, FlightPermission forcePermission,
                String lockKey, String label, boolean defaultValue) {
            this.key = permission.key;
            this.permission = permission;
            this.globalPermission = globalPermission;
            this.forcePermission = forcePermission;
            this.lockKey = lockKey;
            this.label = label;
            this.playerPrefix = key + ".";
            this.defaultValue = defaultValue;
        }

        private boolean matches(String property) {
            return key.equals(property) || lockKey.equals(property) || property.startsWith(playerPrefix);
        }

        private String playerKey(UUID player) {
            return playerPrefix + player;
        }
    }

    /**
     * A flight speed axis (horizontal or vertical) that follows the same personal/global/forced-global
     * pattern as {@link FlightOption}, but for a float multiplier instead of a boolean.
     */
    enum SpeedAxis {
        HORIZONTAL(FlightPermission.SPEED, FlightPermission.SPEED_GLOBAL, FlightPermission.SPEED_FORCE,
                "horizontalSpeedMultiplier", "forceSpeedHorizontal", MIN_SPEED, DEFAULT_MAX_SPEED, 1.0f),
        VERTICAL(FlightPermission.VERTICAL_SPEED, FlightPermission.VERTICAL_SPEED_GLOBAL,
                FlightPermission.VERTICAL_SPEED_FORCE, VERTICAL_SPEED_MULTIPLIER, "forceSpeedVertical",
                MIN_VERTICAL_SPEED_MULTIPLIER, MAX_VERTICAL_SPEED_MULTIPLIER, DEFAULT_VERTICAL_SPEED_MULTIPLIER);

        final String key;
        final FlightPermission permission;
        final FlightPermission globalPermission;
        final FlightPermission forcePermission;
        final float min;
        final float max;
        final float defaultValue;
        private final String lockKey;
        private final String playerPrefix;

        SpeedAxis(FlightPermission permission, FlightPermission globalPermission, FlightPermission forcePermission,
                String key, String lockKey, float min, float max, float defaultValue) {
            this.key = key;
            this.permission = permission;
            this.globalPermission = globalPermission;
            this.forcePermission = forcePermission;
            this.lockKey = lockKey;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.playerPrefix = key + ".";
        }

        private boolean matches(String property) {
            return key.equals(property) || lockKey.equals(property) || property.startsWith(playerPrefix);
        }

        private String playerKey(UUID player) {
            return playerPrefix + player;
        }

        private float parse(String value) {
            float parsed = Float.parseFloat(value);
            if (!(parsed >= min && parsed <= max)) {
                throw new IllegalArgumentException(key + " must be between " + min + " and " + max);
            }
            return parsed;
        }
    }
}
