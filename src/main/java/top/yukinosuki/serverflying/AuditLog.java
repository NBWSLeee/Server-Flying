package top.yukinosuki.serverflying;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/** Append-only audit trail of who changed which global Server Flying setting, and when. */
final class AuditLog {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private final Path path;

    AuditLog(Path path) {
        this.path = path;
    }

    void record(CommandSourceStack source, String action) {
        String line = "[" + TIMESTAMP.format(Instant.now()) + "] " + actorName(source) + " " + action
                + System.lineSeparator();
        try {
            Files.createDirectories(path.toAbsolutePath().getParent());
            Files.writeString(path, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            ServerFlying.LOGGER.error("Could not write to the Server Flying audit log", exception);
        }
    }

    private static String actorName(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return player.getGameProfile().name() + " (" + player.getUUID() + ")";
        }
        return source.getTextName();
    }
}
