package top.yukinosuki.serverflying;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

public class FlyGameTests {
    @GameTest
    public void multiplayerFlightIsIndependent(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer alice = player(helper, GameType.SURVIVAL);
        ServerPlayer bob = player(helper, GameType.SURVIVAL);
        execute(alice, "fly");
        execute(bob, "fly");
        helper.assertTrue(alice.getAbilities().flying && bob.getAbilities().flying,
                "Both players must be able to enable flight independently");
        execute(bob, "fly");
        helper.assertTrue(alice.getAbilities().flying, "Bob's toggle must not affect Alice");
        helper.assertFalse(bob.getAbilities().mayfly, "Bob must lose survival flight when disabled");
        helper.succeed();
    }

    @GameTest
    public void speedRequiresOwnFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer alice = player(helper, GameType.SURVIVAL);
        ServerPlayer bob = player(helper, GameType.SURVIVAL);
        execute(alice, "fly");
        rejects(helper, bob.createCommandSourceStack(), "fly 2");
        helper.assertValueEqual(bob.getAbilities().getFlyingSpeed(), 0.05f,
                "Another player's flight must not unlock speed changes");
        helper.succeed();
    }

    @GameTest
    public void creativeFlightSurvivesDisable(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.CREATIVE);
        execute(player, "fly");
        execute(player, "fly");
        helper.assertTrue(player.getAbilities().mayfly, "Creative players must retain native flight");
        helper.assertFalse(player.getAbilities().flying, "Creative players can stop flying");
        helper.succeed();
    }

    @GameTest
    public void spectatorFlightSurvivesDisable(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SPECTATOR);
        execute(player, "fly");
        execute(player, "fly");
        helper.assertTrue(player.getAbilities().mayfly && player.getAbilities().flying,
                "Spectators must keep flying");
        helper.succeed();
    }

    @GameTest
    public void speedIsBoundedAndRestored(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        player.getAbilities().setFlyingSpeed(0.075f);
        execute(player, "fly");
        execute(player, "fly 2");
        helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.1f, "Speed 2 means twice vanilla speed");
        rejects(helper, player.createCommandSourceStack(), "fly 0");
        rejects(helper, player.createCommandSourceStack(), "fly 101");
        execute(player, "fly");
        helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.075f, "Disabling must restore the previous speed");
        helper.succeed();
    }

    @GameTest
    public void onlyOperatorsCanChangeAccess(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer operatorPlayer = player(helper, GameType.SURVIVAL);
        MinecraftServer server = helper.getLevel().getServer();
        NameAndId operatorId = new NameAndId(operatorPlayer.getGameProfile());
        // The GameTest server defaults new operators to level 0; explicitly grant level 2.
        server.getPlayerList().op(operatorId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
        CommandSourceStack ordinary = player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ALL);
        CommandSourceStack operator = operatorPlayer.createCommandSourceStack();
        helper.assertTrue(clientHasFlyCommand(player), "Ordinary players must receive the public flight command");
        rejects(helper, ordinary, "fly operatorsOnly true");
        execute(ordinary, "fly");
        try {
            execute(operator, "fly operatorsOnly true");
            helper.assertFalse(player.getAbilities().mayfly, "Restricting access must revoke active non-operator flight");
            helper.assertFalse(clientHasFlyCommand(player), "Ordinary players must lose the restricted flight command");
            rejects(helper, ordinary, "fly");
            rejects(helper, ordinary, "fly 2");
            rejects(helper, ordinary, "fly operatorsOnly false");
            execute(operator, "fly");
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertTrue(operatorPlayer.getAbilities().flying, "Operators retain access");
            server.getPlayerList().deop(operatorId);
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertFalse(operatorPlayer.getAbilities().mayfly, "Losing operator status must revoke restricted flight");
        } finally {
            execute(server.createCommandSourceStack(), "fly operatorsOnly false");
            server.getPlayerList().deop(operatorId);
        }
        helper.assertTrue(clientHasFlyCommand(player), "Ordinary players must receive the public flight command again");
        execute(ordinary, "fly");
        helper.assertTrue(player.getAbilities().flying, "Public access can be restored without a restart");
        helper.succeed();
    }

    @GameTest
    public void gameModeChangesPreserveFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        execute(player, "fly");
        execute(player, "fly 2");
        for (GameType mode : new GameType[] { GameType.CREATIVE, GameType.SPECTATOR, GameType.ADVENTURE,
                GameType.SURVIVAL }) {
            player.setGameMode(mode);
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(helper.getLevel().getServer());
            helper.assertTrue(player.getAbilities().mayfly && player.getAbilities().flying,
                    "Changing to " + mode + " must preserve active flight");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.1f, "Mode changes must preserve mod speed");
        }

        player.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(new Abilities()));
        player.setGameMode(GameType.ADVENTURE);
        helper.assertTrue(player.getAbilities().mayfly, "Grounded players must retain permission to fly");
        helper.assertFalse(player.getAbilities().flying, "A mode change must not start flight for a grounded player");
        execute(player, "fly");
        helper.assertFalse(player.getAbilities().mayfly, "Disabling after a mode change must remove mod flight");
        helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f, "Disabling must restore the original speed");
        helper.succeed();
    }

    @GameTest
    public void respawnClearsFlightAndSpeed(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        execute(original, "fly");
        execute(original, "fly 3");
        ServerPlayer respawned = helper.getLevel().getServer().getPlayerList()
                .respawn(original, false, Entity.RemovalReason.KILLED);
        cleanup(helper, respawned);
        helper.assertFalse(respawned.getAbilities().mayfly, "Respawning must clear survival flight");
        helper.assertValueEqual(respawned.getAbilities().getFlyingSpeed(), 0.05f, "Respawning must restore speed");
        execute(respawned, "fly");
        helper.assertTrue(respawned.getAbilities().flying, "The first toggle after respawn must enable flight");
        helper.succeed();
    }

    @GameTest
    public void reconnectRestoresSavedFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        execute(original, "fly");
        execute(original, "fly 2");
        original.setGameMode(GameType.ADVENTURE);
        MinecraftServer server = helper.getLevel().getServer();
        TagValueOutput autosave = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, server.registryAccess());
        original.saveWithoutId(autosave);
        Abilities.Packed vanilla = autosave.buildResult().read("abilities", Abilities.Packed.CODEC).orElseThrow();
        helper.assertFalse(vanilla.mayFly(), "An autosave must keep mod flight out of vanilla abilities");
        helper.assertValueEqual(vanilla.flyingSpeed(), 0.05f, "An autosave must preserve the original flight speed");
        helper.assertTrue(original.getAbilities().flying, "Saving must preserve the player's active flight");

        server.getPlayerList().remove(original);
        helper.assertFalse(original.getAbilities().mayfly, "Disconnect must clear flight before player data is saved");
        helper.assertValueEqual(original.getAbilities().getFlyingSpeed(), 0.05f, "Disconnect must restore speed");
        ServerPlayer reconnected = reconnect(helper, original);
        helper.assertTrue(reconnected.getAbilities().flying, "A saved toggle must restore flight on login");
        helper.assertValueEqual(reconnected.getAbilities().getFlyingSpeed(), 0.1f, "Login must restore the mod speed");
        execute(reconnected, "fly");
        helper.assertFalse(reconnected.getAbilities().mayfly, "The first toggle after login must disable mod flight");
        server.getPlayerList().remove(reconnected);
        helper.assertFalse(reconnect(helper, reconnected).getAbilities().mayfly, "Flight stays off after another login");
        helper.succeed();
    }

    @GameTest
    public void reconnectChecksCurrentPermissions(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        execute(original, "fly");
        server.getPlayerList().remove(original);
        try {
            execute(console, "fly operatorsOnly true");
            ServerPlayer denied = reconnect(helper, original);
            helper.assertFalse(denied.getAbilities().mayfly, "A saved toggle must not bypass current restrictions");
            server.getPlayerList().remove(denied);
        } finally {
            execute(console, "fly operatorsOnly false");
        }
        helper.assertFalse(reconnect(helper, original).getAbilities().mayfly, "A denied toggle must be cleared");
        helper.succeed();
    }

    @GameTest
    public void consoleFlightReportsAnError(GameTestHelper helper) {
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        rejects(helper, console, "fly");
        rejects(helper, console, "fly 2");
        helper.succeed();
    }

    @GameTest
    public void fallDamageFollowsPersonalAndForcedGlobalSettings(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer other = player(helper, GameType.SURVIVAL);
        CommandSourceStack ordinary = player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ALL);
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        execute(player, "fly");
        execute(other, "fly");
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        other.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        ServerboundPlayerAbilitiesPacket stopFlying = new ServerboundPlayerAbilitiesPacket(new Abilities());
        player.connection.handlePlayerAbilities(stopFlying);
        other.connection.handlePlayerAbilities(stopFlying);
        rejects(helper, ordinary, "fly fallDamage global true force");
        try {
            helper.assertFalse(landingDamages(helper, player), "Mod flight should grant immunity by default");
            execute(ordinary, "fly fallDamage");
            execute(console, "fly fallDamage global false force");
            rejects(helper, ordinary, "fly fallDamage");
            rejects(helper, ordinary, "fly fallDamage true");
            rejects(helper, ordinary, "fly fallDamage default");
            helper.assertFalse(landingDamages(helper, player), "The forced value must override personal damage");
            execute(console, "fly fallDamage global force false");
            helper.assertTrue(landingDamages(helper, player), "Unlocking must restore the player's damage setting");
            helper.assertTrue(player.getAbilities().mayfly, "Taking fall damage must preserve permission to fly");
            helper.assertFalse(landingDamages(helper, other), "Personal changes must not affect another player");
            execute(other, "fly fallDamage false");
            execute(console, "fly fallDamage global true");
            helper.assertFalse(landingDamages(helper, other), "A personal override must beat an unlocked global value");
            execute(console, "fly fallDamage global force true");
            helper.assertTrue(landingDamages(helper, other), "Locking must enforce damage for players who opted out");
        } finally {
            execute(console, "fly fallDamage global false force");
            execute(console, "fly fallDamage global force false");
            execute(player, "fly fallDamage default");
            execute(other, "fly fallDamage default");
        }
        helper.succeed();
    }

    @GameTest
    public void settingsPersist(GameTestHelper helper) throws IOException {
        Path directory = Files.createTempDirectory("serverflying-config-test-");
        Path path = directory.resolve("serverflying.properties");
        try {
            FlyConfig config = new FlyConfig(path);
            UUID player = UUID.randomUUID();
            helper.assertFalse(config.operatorsOnly(), "Flight must be public by default");
            helper.assertFalse(config.bypassMovementChecks(), "Movement checks must remain enabled by default");
            helper.assertTrue(Files.readString(path).contains("bypassMovementChecks=false"),
                    "The movement check setting must be written to the server config");
            Files.writeString(path, "bypassMovementChecks=true\n");
            config = new FlyConfig(path);
            helper.assertTrue(config.bypassMovementChecks(), "Movement check bypass must be read from the config");
            config.setOperatorsOnly(true);
            config = new FlyConfig(path);
            helper.assertTrue(config.operatorsOnly(), "Operators-only access must survive reload");
            helper.assertFalse(config.fallDamage(player), "Old settings files must preserve default fall immunity");
            config.setPlayerFallDamage(player, false);
            config.setGlobalFallDamage(true, true);
            config.setOperatorsOnly(false);
            config = new FlyConfig(path);
            helper.assertFalse(config.operatorsOnly(), "Public access must survive reload");
            helper.assertTrue(config.forceFallDamage() && config.fallDamage(player), "The global lock must survive reload");
            config.setGlobalFallDamage(true, false);
            helper.assertFalse(new FlyConfig(path).fallDamage(player), "A saved personal override must survive the lock");
            config.setPlayerFallDamage(player, null);
            helper.assertTrue(new FlyConfig(path).fallDamage(player), "Clearing an override must restore the global default");
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(directory);
        }
        helper.succeed();
    }

    private static boolean landingDamages(GameTestHelper helper, ServerPlayer player) {
        float health = player.getHealth();
        Blocks.STONE.fallOn(helper.getLevel(), Blocks.STONE.defaultBlockState(), BlockPos.containing(player.position()),
                player, 8.0);
        return player.getHealth() < health;
    }

    private static ServerPlayer player(GameTestHelper helper, GameType mode) {
        return player(helper, mode, new GameProfile(UUID.randomUUID(), "FlyTest"));
    }

    private static ServerPlayer player(GameTestHelper helper, GameType mode, GameProfile profile) {
        ServerPlayer player = join(helper, profile, Optional.empty());
        player.setGameMode(mode);
        return player;
    }

    private static ServerPlayer reconnect(GameTestHelper helper, ServerPlayer previous) {
        Optional<CompoundTag> data = helper.getLevel().getServer().getPlayerList().loadPlayerData(previous.nameAndId());
        return join(helper, previous.getGameProfile(), Optional.of(data.orElseThrow()));
    }

    private static ServerPlayer join(GameTestHelper helper, GameProfile profile, Optional<CompoundTag> data) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, cookie.clientInformation());
        data.ifPresent(tag -> player.load(TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), tag)));
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        cleanup(helper, player);
        return player;
    }

    private static void cleanup(GameTestHelper helper, ServerPlayer player) {
        helper.runBeforeTestEnd(() -> {
            if (helper.getLevel().getServer().getPlayerList().getPlayers().contains(player)) {
                helper.getLevel().getServer().getPlayerList().remove(player);
            }
        });
    }

    private static void execute(ServerPlayer player, String command) throws CommandSyntaxException {
        execute(player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ALL), command);
    }

    private static void execute(CommandSourceStack source, String command) throws CommandSyntaxException {
        source.getServer().getCommands().parseBox().parse(command, ParseContext.of(source))
                .unpack().executeAll(source, ExecutionCommandSource.resultConsumer());
    }

    private static boolean clientHasFlyCommand(ServerPlayer player) {
        ClientboundCommandsPacket packet = player.level().getServer().getCommands().suggestionBox().toPacket(player);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ClientboundCommandsPacket.STREAM_CODEC.encode(buffer, packet);
            SuggestionBox clientCommands = SuggestionBox.fromPacket(ClientboundCommandsPacket.STREAM_CODEC.decode(buffer));
            return clientCommands.parse("fly", new ServerPlayerSuggestionContext(player)).parseResults()
                    .getContext().getCommand() != null;
        } finally {
            buffer.release();
        }
    }

    private static void rejects(GameTestHelper helper, CommandSourceStack source, String command) {
        try {
            execute(source, command);
        } catch (CommandSyntaxException expected) {
            return;
        }
        helper.fail("Command should have failed: " + command);
    }
}
