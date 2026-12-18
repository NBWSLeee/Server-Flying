package top.yukinosuki.serverflying;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;

final class FlyConfig {
    static final float MIN_SPEED = 0.1f;
    static final float DEFAULT_MAX_SPEED = 100.0f;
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
                        || key.equals(FORCE_FALL_DAMAGE) || key.startsWith(PLAYER_FALL_DAMAGE)
                        || Arrays.stream(FlightPermission.values()).anyMatch(p -> p.operatorsOnlyKey.equals(key))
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
            maxSpeed = Float.parseFloat(properties.getProperty(MAX_SPEED, Float.toString(DEFAULT_MAX_SPEED)).trim());
            if (!(maxSpeed >= MIN_SPEED && maxSpeed <= DEFAULT_MAX_SPEED)) {
                throw new IllegalArgumentException("maxSpeed must be between 0.1 and 100");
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

    boolean operatorsOnly(FlightPermission permission) {
        return Boolean.parseBoolean(properties.getProperty(permission.operatorsOnlyKey));
    }

    void setOperatorsOnly(FlightPermission permission, boolean value) throws IOException {
        save(permission.operatorsOnlyKey, Boolean.toString(value));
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
                        Operator settings use permissions.fly.operatorsOnly, permissions.speed.operatorsOnly,
                        and permissions.noclip.operatorsOnly. Safe noclip exit defaults to true.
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

    enum FlightPermission {
        FLY("fly"),
        SPEED("speed"),
        NOCLIP("noclip");

        final String key;
        final PermissionNode<Boolean> node;
        private final String operatorsOnlyKey;

        FlightPermission(String key) {
            this.key = key;
            this.node = PermissionNode.of("serverflying", key);
            this.operatorsOnlyKey = "permissions." + key + ".operatorsOnly";
        }
    }

    enum FlightOption {
        NOCLIP("noclip", "forceNoclip", "noclip", false),
        INSTANT_STOP("instantStop", "forceInstantStop", "instant stop", false),
        SAFE_EXIT("safeExit", "forceSafeExit", "safe noclip exit", true);

        final String key;
        final String label;
        private final String lockKey;
        private final String playerPrefix;
        private final boolean defaultValue;

        FlightOption(String key, String lockKey, String label, boolean defaultValue) {
            this.key = key;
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
