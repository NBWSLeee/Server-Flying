package top.yukinosuki.serverflying;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.UUID;

final class FlyConfig {
    private static final String OPERATORS_ONLY = "operatorsOnly";
    private static final String BYPASS_MOVEMENT_CHECKS = "bypassMovementChecks";
    private static final String FALL_DAMAGE = "fallDamage";
    private static final String FORCE_FALL_DAMAGE = "forceFallDamage";
    private static final String PLAYER_FALL_DAMAGE = "fallDamage.";
    private final Path path;
    private Properties properties = new Properties();

    FlyConfig(Path path) throws IOException {
        this.path = path;
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                properties.load(reader);
            }
            for (String key : properties.stringPropertyNames()) {
                if (key.equals(OPERATORS_ONLY) || key.equals(BYPASS_MOVEMENT_CHECKS) || key.equals(FALL_DAMAGE)
                        || key.equals(FORCE_FALL_DAMAGE) || key.startsWith(PLAYER_FALL_DAMAGE)
                        || FlightOption.PHASE.matches(key) || FlightOption.INSTANT_STOP.matches(key)) {
                    String value = properties.getProperty(key).trim();
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                        throw new IOException(key + " must be true or false in " + path);
                    }
                    properties.setProperty(key, value);
                }
            }
        }
        if (!properties.containsKey(BYPASS_MOVEMENT_CHECKS)) {
            properties.setProperty(BYPASS_MOVEMENT_CHECKS, "false");
            save(properties);
        }
    }

    boolean operatorsOnly() {
        return Boolean.parseBoolean(properties.getProperty(OPERATORS_ONLY));
    }

    boolean bypassMovementChecks() {
        return Boolean.parseBoolean(properties.getProperty(BYPASS_MOVEMENT_CHECKS));
    }

    void setOperatorsOnly(boolean value) throws IOException {
        save(OPERATORS_ONLY, value);
    }

    boolean globalFallDamage() {
        return Boolean.parseBoolean(properties.getProperty(FALL_DAMAGE));
    }

    boolean forceFallDamage() {
        return Boolean.parseBoolean(properties.getProperty(FORCE_FALL_DAMAGE));
    }

    boolean globalValue(FlightOption option) {
        return Boolean.parseBoolean(properties.getProperty(option.key));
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
        save(PLAYER_FALL_DAMAGE + player, enabled);
    }

    void setPlayerValue(FlightOption option, UUID player, Boolean enabled) throws IOException {
        save(option.playerKey(player), enabled);
    }

    private void save(String key, Boolean value) throws IOException {
        Properties updated = new Properties();
        updated.putAll(properties);
        if (value == null) {
            updated.remove(key);
        } else {
            updated.setProperty(key, value.toString());
        }
        save(updated);
    }

    private void save(Properties updated) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "serverflying-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                updated.store(writer, "Server Flying settings. Enable bypassMovementChecks for high-speed flight.");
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

    enum FlightOption {
        PHASE("phase", "forcePhase", "phase mode"),
        INSTANT_STOP("instantStop", "forceInstantStop", "instant stop");

        final String key;
        final String label;
        private final String lockKey;
        private final String playerPrefix;

        FlightOption(String key, String lockKey, String label) {
            this.key = key;
            this.lockKey = lockKey;
            this.label = label;
            this.playerPrefix = key + ".";
        }

        private boolean matches(String property) {
            return key.equals(property) || lockKey.equals(property) || property.startsWith(playerPrefix);
        }

        private String playerKey(UUID player) {
            return playerPrefix + player;
        }
    }
}
