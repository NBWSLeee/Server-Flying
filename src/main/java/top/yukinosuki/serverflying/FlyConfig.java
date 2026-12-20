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
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;

final class FlyConfig {
    static final float MIN_SPEED = 0.1f;
    static final float DEFAULT_MAX_SPEED = 100.0f;
    static final int MAX_PRESETS = 16;
    private static final String DIMENSION_SPEED_PREFIX = "dimensionMaxSpeed.";
    private static final String GRANT_PREFIX = "flightGrant.";
    private static final String PRESET_PREFIX = "speedPreset.";
    private static final String ACTION_BAR_PREFIX = "actionBar.";
    private static final String MAX_SPEED = "maxSpeed";
    private static final String DISABLED_DIMENSIONS = "disabledDimensions";
    private static final String SERVER_LANGUAGE = "language.server";
    private static final String PLAYER_LANGUAGE_PREFIX = "language.player.";
    private static final String FALL_DAMAGE = "fallDamage";
    private static final String FORCE_FALL_DAMAGE = "forceFallDamage";
    private static final String PLAYER_FALL_DAMAGE = "fallDamage.";
    private final Path path;
    private Properties properties = new Properties();
    private float maxSpeed = DEFAULT_MAX_SPEED;
    private Set<String> disabledDimensions = Set.of();

    FlyConfig(Path path) throws IOException {
        this.path = path;
        boolean exists = Files.exists(path);
        if (exists) {
            try (Reader reader = Files.newBufferedReader(path)) {
                properties.load(reader);
            }
            properties.remove("bypassMovementChecks");
            for (String key : properties.stringPropertyNames()) {
                if (key.equals(FALL_DAMAGE)
                        || key.startsWith(ACTION_BAR_PREFIX) || key.equals(FORCE_FALL_DAMAGE) || key.startsWith(PLAYER_FALL_DAMAGE)
                        || Arrays.stream(FlightOption.values()).anyMatch(option -> option.matches(key))) {
                    String value = properties.getProperty(key).trim();
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                        throw new IOException(key + " must be true or false in " + path);
                    }
                    properties.setProperty(key, value);
                }
            }
        }
        try {
            for (FlightPermission permission : FlightPermission.values()) {
                String value = properties.getProperty(permission.configKey);
                if (value != null) {
                    int level = Integer.parseInt(value.trim());
                    checkPermissionLevel(permission, level);
                    properties.setProperty(permission.configKey, Integer.toString(level));
                }
            }
            maxSpeed = parseSpeed(MAX_SPEED, properties.getProperty(MAX_SPEED, Float.toString(DEFAULT_MAX_SPEED)).trim());
            for (String key : properties.stringPropertyNames()) {
                String value = properties.getProperty(key).trim();
                if (key.startsWith(DIMENSION_SPEED_PREFIX) || key.startsWith(PRESET_PREFIX)) {
                    properties.setProperty(key, Float.toString(parseSpeed(key, value)));
                } else if (key.startsWith(GRANT_PREFIX)) {
                    FlightGrant grant = FlightGrant.parse(value);
                    properties.setProperty(key, grant.encode());
                }
            }
            Set<String> dimensions = new TreeSet<>();
            for (String entry : properties.getProperty(DISABLED_DIMENSIONS, "").split(",")) {
                if (entry.isBlank()) {
                    continue;
                }
                Identifier dimension = Identifier.tryParse(entry.trim());
                if (dimension == null) {
                    throw new IllegalArgumentException("Invalid dimension ID: " + entry.trim());
                }
                dimensions.add(dimension.toString());
            }
            disabledDimensions = Set.copyOf(dimensions);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid flight settings in " + path + ": " + exception.getMessage(), exception);
        }
        if (!exists) {
            save(properties);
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

    boolean globalFallDamage() {
        return Boolean.parseBoolean(properties.getProperty(FALL_DAMAGE));
    }

    boolean forceFallDamage() {
        return Boolean.parseBoolean(properties.getProperty(FORCE_FALL_DAMAGE));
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

    boolean fallDamage(UUID player) {
        String override = properties.getProperty(PLAYER_FALL_DAMAGE + player);
        return forceFallDamage() || override == null ? globalFallDamage() : Boolean.parseBoolean(override);
    }

    String source(FlightOption option, UUID player) {
        return settingSource(isForced(option), option.playerKey(player));
    }

    String fallDamageSource(UUID player) {
        return settingSource(forceFallDamage(), PLAYER_FALL_DAMAGE + player);
    }

    private String settingSource(boolean forced, String playerKey) {
        if (forced) {
            return "setting.source.locked";
        }
        return properties.containsKey(playerKey) ? "setting.source.personal" : "setting.source.global";
    }

    void setGlobalFallDamage(boolean enabled, boolean forced) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        updated.setProperty(FALL_DAMAGE, Boolean.toString(enabled));
        updated.setProperty(FORCE_FALL_DAMAGE, Boolean.toString(forced));
        save(updated);
    }

    void setGlobalValue(FlightOption option, boolean enabled, boolean forced) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        updated.setProperty(option.key, Boolean.toString(enabled));
        updated.setProperty(option.lockKey, Boolean.toString(forced));
        save(updated);
    }

    void setPlayerFallDamage(UUID player, Boolean enabled) throws IOException {
        save(PLAYER_FALL_DAMAGE + player, enabled == null ? null : enabled.toString());
    }

    void setPlayerValue(FlightOption option, UUID player, Boolean enabled) throws IOException {
        save(option.playerKey(player), enabled == null ? null : enabled.toString());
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
                        maxSpeed is a multiplier (0.1 to 100). disabledDimensions is a comma-separated list of dimension IDs.
                        permissions.<feature>.level sets the minimum OP level (0 to 4).
                        Use /fly permissions list to see the current settings. Safe noclip exit defaults to true.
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
        DIMENSION("dimension", 2),
        DIMENSION_SPEED("dimensionSpeed", 2),
        PLAYER("player", 2),
        GRANT("grant", 2),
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
        MANAGE("manage", 2);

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
}
