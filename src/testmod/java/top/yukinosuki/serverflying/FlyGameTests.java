package top.yukinosuki.serverflying;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import top.yukinosuki.serverflying.FlyConfig.FlightOption;
import top.yukinosuki.serverflying.FlyConfig.FlightPermission;

public class FlyGameTests {
    @GameTest
    public void flightFeedbackUsesEachPlayersLanguage(GameTestHelper helper) throws CommandSyntaxException {
        PositionTest player = positionTest(helper);
        String[][] languages = {
                {"en_us", "Flying enabled!", "Server Flying: flying"},
                {"zh_cn", "已开启飞行！", "飞行状态：正在飞行"},
                {"ja_jp", "飛行を有効にしました。", "飛行状態：飛行中"},
                {"xx_zz", "Flying enabled!", "Server Flying: flying"}
        };
        for (String[] language : languages) {
            setClientLanguage(player.player(), language[0]);
            execute(player.player(), "fly");
            helper.assertValueEqual(systemMessage(player).getString(), language[1], "Flight feedback for " + language[0]);
            execute(player.player(), "fly status");
            helper.assertTrue(systemMessage(player).getString().contains(language[2]), "Flight status for " + language[0]);
            execute(player.player(), "fly");
            systemMessage(player);
        }

        setClientLanguage(player.player(), "zh_cn");
        player.player().level().getServer().getCommands().performPrefixedCommand(
                player.player().createCommandSourceStack(), "fly speed 2");
        helper.assertValueEqual(systemMessage(player).getString(), "请先用 /fly 开启飞行，再调整速度。",
                "Command errors must use the player's language");
        helper.succeed();
    }

    @GameTest
    public void adminFeedbackUsesRecipientLanguages(GameTestHelper helper) {
        PositionTest chinese = positionTest(helper);
        PositionTest japanese = positionTest(helper);
        MinecraftServer server = helper.getLevel().getServer();
        NameAndId chineseId = chinese.player().nameAndId();
        NameAndId japaneseId = japanese.player().nameAndId();
        setClientLanguage(chinese.player(), "zh_cn");
        setClientLanguage(japanese.player(), "ja_jp");
        server.getPlayerList().op(chineseId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
        server.getPlayerList().op(japaneseId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
        try {
            server.getCommands().performPrefixedCommand(chinese.player().createCommandSourceStack(), "fly maxSpeed 100");
            helper.assertTrue(systemMessage(chinese).getString().contains("飞行速度上限已设为 100.0 倍。"),
                    "Chinese operator must receive localized feedback");
            helper.assertTrue(systemMessage(japanese).getString().contains("飛行速度の上限を 100.0 倍に設定しました。"),
                    "Japanese operator must receive localized feedback from the same command");
            helper.assertValueEqual(Messages.message("speed.maximum_set", 100.0f).getString(),
                    "Maximum flight speed set to 100.0x.", "Console feedback must have an English fallback");
        } finally {
            server.getPlayerList().deop(chineseId);
            server.getPlayerList().deop(japaneseId);
        }
        helper.succeed();
    }

    @GameTest
    public void globalSettingsNotifyEveryPlayerOnce(GameTestHelper helper) throws CommandSyntaxException {
        PositionTest operator = positionTest(helper);
        PositionTest player = positionTest(helper);
        MinecraftServer server = helper.getLevel().getServer();
        RconConsoleSource console = new RconConsoleSource(server);
        NameAndId operatorId = operator.player().nameAndId();
        server.getPlayerList().op(operatorId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
        setClientLanguage(operator.player(), "en_us");
        setClientLanguage(player.player(), "zh_cn");
        systemMessage(operator);
        systemMessage(player);
        try {
            execute(operator.player().createCommandSourceStack(), "fly translucentView global");
            helper.assertValueEqual(systemMessages(operator).stream().map(Component::getString).toList(),
                    List.of("Global Server Flying Translucent View is disabled (players can override it)."),
                    "The global query must report the existing default to the caller");
            helper.assertTrue(systemMessages(player).isEmpty(), "Reading a global setting must not broadcast");
            execute(operator.player().createCommandSourceStack(), "fly translucentView global true");
            helper.assertValueEqual(systemMessages(operator).stream().map(Component::getString).toList(),
                    List.of("Global Server Flying Translucent View is enabled (players can override it)."),
                    "The player who ran the command must receive exactly one result");
            helper.assertValueEqual(systemMessages(player).stream().map(Component::getString).toList(),
                    List.of("全服通透视野：已开启（玩家可修改个人设置）。"),
                    "An ordinary player must get the result in their language");

            execute(console.createCommandSourceStack(), "fly fallDamage global false force");
            String locked = "Global Server Flying fall damage is disabled (locked for all players).";
            helper.assertValueEqual(console.getCommandResponse(), locked, "RCON must receive the command result");
            helper.assertValueEqual(systemMessages(operator).stream().map(Component::getString).toList(),
                    List.of(locked), "Locking a global setting must send one message to the operator");
            helper.assertValueEqual(systemMessages(player).size(), 1, "Locking must notify ordinary players");

            execute(server.createCommandSourceStack(), "fly fallDamage global force false");
            helper.assertValueEqual(systemMessages(operator).size(), 1, "Unlocking must notify the operator once");
            helper.assertValueEqual(systemMessages(player).size(), 1, "Unlocking must notify ordinary players");

            execute(operator.player(), "fly translucentView false");
            helper.assertValueEqual(systemMessages(operator).size(), 1, "Personal settings must confirm to their owner");
            helper.assertTrue(systemMessages(player).isEmpty(), "Personal settings must not notify other players");
        } finally {
            server.getPlayerList().deop(operatorId);
            CommandSourceStack cleanup = server.createCommandSourceStack().withSuppressedOutput();
            execute(cleanup, "fly translucentView global false");
            execute(cleanup, "fly fallDamage global false");
        }
        helper.succeed();
    }

    @GameTest
    public void languageCommandsKeepPlayerAndConsolePreferencesIndependent(GameTestHelper helper)
            throws CommandSyntaxException {
        PositionTest test = positionTest(helper);
        ServerPlayer player = test.player();
        MinecraftServer server = player.level().getServer();
        RconConsoleSource console = new RconConsoleSource(server);
        setClientLanguage(player, "zh_cn");
        rejects(helper, player.createCommandSourceStack(), "fly language server ja_jp");
        rejects(helper, player.createCommandSourceStack(), "fly language xx_zz");
        try {
            execute(player, "fly language en_us");
            helper.assertValueEqual(systemMessage(test).getString(), "Server Flying message language: en_us.",
                    "Newly supported languages must be selectable by command");
            execute(player, "fly language ja_jp");
            helper.assertValueEqual(systemMessage(test).getString(), "Server Flying のメッセージ言語：ja_jp。",
                    "The language change must be confirmed in the player's chosen language");
            execute(console.createCommandSourceStack(), "fly language server zh_cn");
            helper.assertValueEqual(console.getCommandResponse(), "Server Flying 控制台语言：zh_cn。",
                    "The console must use its own language preference");

            execute(player, "fly language");
            helper.assertValueEqual(systemMessage(test).getString(), "Server Flying のメッセージ言語：ja_jp。",
                    "Changing the console language must leave the player's preference in effect");
            execute(player, "fly language default");
            helper.assertValueEqual(systemMessage(test).getString(), "Server Flying 跟随游戏语言（当前使用 zh_cn）。",
                    "Resetting a player preference must resume following the client's language");
            console.prepareForCommand();
            execute(console.createCommandSourceStack(), "fly maxSpeed");
            helper.assertValueEqual(console.getCommandResponse(), "飞行速度上限：100.0 倍",
                    "Resetting a player preference must leave the console's language in effect");
        } finally {
            execute(player, "fly language default");
            console.prepareForCommand();
            execute(console.createCommandSourceStack(), "fly language server default");
        }
        helper.assertValueEqual(console.getCommandResponse(), "Server Flying console uses its default language (en_us).",
                "Resetting the console language must restore its English default");
        helper.succeed();
    }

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
        rejects(helper, bob.createCommandSourceStack(), "fly speed 2");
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
        execute(player, "fly true");
        execute(player, "fly true");
        execute(player, "fly speed 2");
        helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.1f, "Speed 2 means twice vanilla speed");
        rejects(helper, player.createCommandSourceStack(), "fly speed 0");
        rejects(helper, player.createCommandSourceStack(), "fly speed 101");
        execute(player, "fly false");
        execute(player, "fly false");
        helper.assertFalse(player.getAbilities().mayfly, "Repeated false must leave flight disabled");
        helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.075f, "Disabling must restore the previous speed");
        helper.succeed();
    }

    @GameTest
    public void permissionEditingUsesItsConfiguredLevel(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer operatorPlayer = player(helper, GameType.SURVIVAL);
        MinecraftServer server = helper.getLevel().getServer();
        NameAndId operatorId = new NameAndId(operatorPlayer.getGameProfile());
        CommandSourceStack console = server.createCommandSourceStack();
        server.getPlayerList().op(operatorId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
        CommandSourceStack ordinary = player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.ALL));
        CommandSourceStack operator = operatorPlayer.createCommandSourceStack();
        helper.assertTrue(clientHasFlyCommand(player), "Ordinary players must receive the public flight command");
        rejects(helper, operator, "fly operatorsOnly true");
        rejects(helper, ordinary, "fly permissions set fly 2");
        execute(ordinary, "fly");
        try {
            execute(operator, "fly permissions set fly 2");
            helper.assertFalse(player.getAbilities().mayfly, "Restricting access must revoke active non-operator flight");
            helper.assertFalse(clientHasFlyCommand(player), "Ordinary players must lose the restricted flight command");
            rejects(helper, ordinary, "fly");
            rejects(helper, ordinary, "fly true");
            rejects(helper, ordinary, "fly speed 2");
            rejects(helper, ordinary, "fly permissions set fly 0");
            execute(operator, "fly permissions set manage 3");
            rejects(helper, operator, "fly permissions set fly 0");
            rejects(helper, operator, "fly permissions set manage 2");
            execute(console, "fly permissions set manage 2");
            execute(operator, "fly permissions set fly 2");
            execute(operator, "fly");
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertTrue(operatorPlayer.getAbilities().flying, "Operators retain access");
            server.getPlayerList().deop(operatorId);
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertFalse(operatorPlayer.getAbilities().mayfly, "Losing operator status must revoke restricted flight");
        } finally {
            execute(console, "fly permissions set manage 2");
            execute(console, "fly permissions set fly 0");
            server.getPlayerList().deop(operatorId);
        }
        helper.assertTrue(clientHasFlyCommand(player), "Ordinary players must receive the public flight command again");
        execute(ordinary, "fly");
        helper.assertTrue(player.getAbilities().flying, "Public access can be restored without a restart");
        helper.succeed();
    }

    @GameTest
    public void permissionLevelsSeparateListFeaturesAndLocks(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        PositionTest operator = positionTest(helper);
        MinecraftServer server = player.level().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        NameAndId operatorId = operator.player().nameAndId();
        server.getPlayerList().op(operatorId, Optional.of(LevelBasedPermissionSet.MODERATOR), Optional.empty());
        try {
            rejects(helper, player.createCommandSourceStack(), "fly permissions list");
            rejects(helper, operator.player().createCommandSourceStack(), "fly permissions list");
            rejects(helper, console, "fly permissions set list 5");
            rejects(helper, console, "fly permissions set list -1");
            execute(console, "fly permissions set list 1");
            execute(console, "fly permissions set translucentView 2");
            execute(console, "fly permissions set translucentViewGlobal 1");
            execute(console, "fly permissions set translucentViewForce 3");
            CommandSourceStack moderator = operator.player().createCommandSourceStack();
            rejects(helper, player.createCommandSourceStack(), "fly permissions list");
            rejects(helper, moderator, "fly permissions set list 0");
            execute(moderator, "fly permissions list");
            String levels = systemMessage(operator).getString();
            helper.assertTrue(levels.contains("permission list — Minimum OP level: 1")
                    && levels.contains("Translucent View — Minimum OP level: 2")
                    && levels.contains("Translucent View (global) — Minimum OP level: 1")
                    && levels.contains("Translucent View (global lock) — Minimum OP level: 3")
                    && levels.contains("permission management — Minimum OP level: 2"),
                    "The list must include the levels for viewing, editing, and all three feature actions");
            rejects(helper, moderator, "fly translucentView true");
            execute(moderator, "fly translucentView global true");
            rejects(helper, moderator, "fly translucentView global false force");
            rejects(helper, moderator, "fly translucentView global force true");
            execute(console, "fly translucentView global false force");
            rejects(helper, moderator, "fly translucentView global true");
            rejects(helper, moderator, "fly translucentView global force false");

            execute(player, "fly");
            execute(console, "fly translucentView global true force");
            helper.assertFalse(ServerFlying.isTranslucentViewActive(player), "A forced value must respect the player's level");
            execute(console, "fly permissions set translucentView 0");
            helper.assertTrue(ServerFlying.isTranslucentViewActive(player), "Lowering the threshold must take effect in flight");
            execute(console, "fly permissions set translucentView 2");
            helper.assertFalse(ServerFlying.isTranslucentViewActive(player), "Raising the threshold must revoke the feature in flight");

            execute(console, "fly permissions set manage 1");
            execute(moderator, "fly permissions set list 2");
            rejects(helper, moderator, "fly permissions list");
            execute(moderator, "fly permissions set list 1");
            execute(moderator, "fly permissions list");
            helper.assertTrue(systemMessage(operator).getString().contains("permission management — Minimum OP level: 1"),
                    "The list must report the updated editing level");
            setClientLanguage(operator.player(), "zh_cn");
            execute(moderator, "fly permissions list translucentView");
            helper.assertValueEqual(systemMessage(operator).getString(), "通透视野（最低 OP 等级：2）",
                    "The single-feature query must only return that feature in the caller's language");
            execute(moderator, "fly permissions set list 1");
            helper.assertTrue(systemMessage(operator).getString().contains("权限列表（最低 OP 等级：1）"),
                    "The editing result must use the player's language for the feature name");
            execute(moderator, "fly permissions list");
            helper.assertTrue(systemMessage(operator).getString().contains("权限管理（最低 OP 等级：1）"),
                    "The list must use the player's language for the feature name");
            server.getCommands().performPrefixedCommand(moderator, "fly translucentView");
            helper.assertTrue(systemMessage(operator).getString().contains("你没有权限：通透视野（最低 OP 等级：2）。"),
                    "The level error must include localized feedback and the required OP level");
        } finally {
            execute(console, "fly translucentView global false force");
            execute(console, "fly translucentView global force false");
            execute(console, "fly permissions set list 2");
            execute(console, "fly permissions set manage 2");
            execute(console, "fly permissions set translucentView 0");
            execute(console, "fly permissions set translucentViewGlobal 2");
            execute(console, "fly permissions set translucentViewForce 2");
            server.getPlayerList().deop(operatorId);
        }
        helper.succeed();
    }

    @GameTest
    public void gameModeChangesPreserveFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        execute(player, "fly");
        execute(player, "fly speed 2");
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
    public void noclipSupportsPersonalAndForcedGlobalSettings(GameTestHelper helper)
            throws CommandSyntaxException {
        ServerPlayer alice = player(helper, GameType.SURVIVAL);
        ServerPlayer bob = player(helper, GameType.SURVIVAL);
        ServerPlayer charlie = player(helper, GameType.SURVIVAL);
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        execute(alice, "fly");
        execute(bob, "fly");
        execute(charlie, "fly");

        try {
            execute(alice, "fly noclip true");
            execute(bob, "fly noclip false");
            helper.assertTrue(ServerFlying.isNoclipActive(alice), "A personal noclip setting must apply while flying");
            helper.assertFalse(ServerFlying.isNoclipActive(bob), "A personal setting must not affect another player");
            helper.assertFalse(alice.isCreative() || alice.isSpectator(),
                    "Noclip must keep the player's normal game mode");
            helper.assertTrue(alice.getAbilities().mayBuild, "Noclip must preserve normal build permissions");
            rejects(helper, alice.createCommandSourceStack(), "fly noclip global true");

            execute(console, "fly noclip global true");
            helper.assertTrue(ServerFlying.isNoclipActive(alice) && ServerFlying.isNoclipActive(charlie),
                    "The global setting must apply to players without personal overrides");
            helper.assertFalse(ServerFlying.isNoclipActive(bob), "An unlocked global setting must respect personal overrides");

            execute(console, "fly noclip global false force");
            helper.assertFalse(ServerFlying.isNoclipActive(alice) || ServerFlying.isNoclipActive(bob)
                            || ServerFlying.isNoclipActive(charlie),
                    "A forced global setting must apply to every player immediately");
            rejects(helper, alice.createCommandSourceStack(), "fly noclip true");

            execute(console, "fly noclip global force false");
            helper.assertTrue(ServerFlying.isNoclipActive(alice), "Unlocking must restore Alice's saved personal setting");
            helper.assertFalse(ServerFlying.isNoclipActive(bob), "Unlocking must restore Bob's saved personal setting");
            helper.assertFalse(ServerFlying.isNoclipActive(charlie), "Unlocking must restore Charlie's global setting");

            execute(console, "fly noclip global true");
            execute(console, "fly noclip global force true");
            helper.assertTrue(ServerFlying.isNoclipActive(alice) && ServerFlying.isNoclipActive(bob)
                            && ServerFlying.isNoclipActive(charlie),
                    "Locking the enabled global setting must enable noclip for all players");
            rejects(helper, bob.createCommandSourceStack(), "fly noclip default");
        } finally {
            execute(console, "fly noclip global false force");
            execute(console, "fly noclip global force false");
            execute(alice, "fly noclip default");
            execute(bob, "fly noclip default");
            execute(charlie, "fly noclip default");
            execute(alice, "fly");
            execute(bob, "fly");
            execute(charlie, "fly");
        }
        helper.succeed();
    }

    @GameTest
    public void instantStopFollowsFlightAccessAndGlobalLock(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer other = player(helper, GameType.SURVIVAL);
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        try {
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "Instant stop must be off by default");
            execute(player, "fly instantStop");
            execute(player, "fly");
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "A query must keep the setting off");
            execute(player, "fly");
            execute(player, "fly instantStop true");
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "Turning on the setting must not grant flight");
            execute(player, "fly");
            execute(other, "fly");
            helper.assertTrue(ServerFlying.isInstantStopActive(player), "Flight must use the saved personal setting");
            helper.assertFalse(ServerFlying.isInstantStopActive(other), "Other players must keep the global default");
            rejects(helper, player.createCommandSourceStack(), "fly instantStop global true");

            execute(player, "fly instantStop false");
            execute(console, "fly instantStop global true");
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "The personal override must apply while unlocked");
            helper.assertTrue(ServerFlying.isInstantStopActive(other), "The global default must apply to other players");
            execute(console, "fly instantStop global force true");
            helper.assertTrue(ServerFlying.isInstantStopActive(player), "The locked global value must override the player");
            rejects(helper, player.createCommandSourceStack(), "fly instantStop false");
            rejects(helper, player.createCommandSourceStack(), "fly instantStop default");

            execute(console, "fly instantStop global false force");
            helper.assertFalse(ServerFlying.isInstantStopActive(other), "Administrators must also be able to force it off");
            execute(console, "fly instantStop global true force");
            execute(console, "fly instantStop global force false");
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "Unlocking must restore the personal override");
            execute(player, "fly instantStop default");
            helper.assertTrue(ServerFlying.isInstantStopActive(player), "Clearing the override must follow the global value");

            player.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(new Abilities()));
            helper.assertFalse(ServerFlying.isInstantStopActive(player), "Stopping active flight must stop applying the setting");
            execute(player, "fly");
            helper.assertFalse(player.hasAttached(ServerFlying.ACTIVE_INSTANT_STOP), "Disabling flight must clear client sync");
        } finally {
            execute(console, "fly instantStop global false force");
            execute(console, "fly instantStop global force false");
            execute(player, "fly instantStop default");
        }
        helper.succeed();
    }

    @GameTest
    public void translucentViewFollowsFlightAndGlobalLock(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer other = player(helper, GameType.SURVIVAL);
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        try {
            execute(player, "fly translucentView true");
            helper.assertFalse(ServerFlying.isTranslucentViewActive(player), "Translucent View requires active flight");
            execute(player, "fly");
            execute(other, "fly");
            helper.assertTrue(ServerFlying.isTranslucentViewActive(player), "The personal setting must apply in flight");
            helper.assertFalse(ServerFlying.isNoclipActive(player), "Translucent View must leave block collision enabled");
            helper.assertFalse(ServerFlying.isTranslucentViewActive(other), "The personal setting must affect only its owner");
            helper.assertTrue(status(player).contains("Translucent View: enabled (personal setting), active"),
                    "Flight status must display the active personal setting");

            rejects(helper, player.createCommandSourceStack(), "fly translucentView global true");
            execute(console, "fly translucentView global true");
            helper.assertTrue(ServerFlying.isTranslucentViewActive(other), "Players without an override must follow the global setting");
            execute(console, "fly translucentView global false force");
            helper.assertFalse(ServerFlying.isTranslucentViewActive(player), "The global lock must override the personal setting");
            rejects(helper, player.createCommandSourceStack(), "fly translucentView default");
            execute(console, "fly translucentView global true force");
            helper.assertTrue(ServerFlying.isTranslucentViewActive(other), "The forced setting must reach other flying players");
            execute(console, "fly translucentView global false");
            execute(console, "fly translucentView global force false");
            helper.assertTrue(ServerFlying.isTranslucentViewActive(player), "Unlocking must restore the personal setting");
            execute(player, "fly");
            helper.assertFalse(player.hasAttached(ServerFlying.ACTIVE_TRANSLUCENT_VIEW), "Disabling flight must clear client sync");
        } finally {
            execute(console, "fly translucentView global false force");
            execute(console, "fly translucentView global force false");
            execute(player, "fly translucentView default");
        }
        helper.succeed();
    }

    @GameTest
    public void highSpeedFlightStillChecksExcessiveMovement(GameTestHelper helper) throws CommandSyntaxException {
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 80, 1.5));
        Vec3 target = start.add(0, 18, 0);

        PositionTest normal = positionTest(helper);
        execute(normal.player(), "fly");
        moveFrom(helper, normal.player(), normal.channel(), start, target);
        helper.assertValueEqual(normal.player().position(), start, "Normal flight must still use the vanilla limit");

        PositionTest fast = positionTest(helper);
        execute(fast.player(), "fly");
        execute(fast.player(), "fly speed horizontal 50");
        moveFrom(helper, fast.player(), fast.channel(), start, target);
        helper.assertValueEqual(fast.player().position(), target, "The server must accept approved high-speed movement");

        PositionTest tooFast = positionTest(helper);
        execute(tooFast.player(), "fly");
        execute(tooFast.player(), "fly speed horizontal 50");
        moveFrom(helper, tooFast.player(), tooFast.channel(), start, start.add(0, 140, 0));
        helper.assertValueEqual(tooFast.player().position(), start, "High-speed flight must still reject excessive movement");
        helper.succeed();
    }

    @GameTest
    public void noclipAllowsWallMovementOnlyDuringFlight(GameTestHelper helper) throws CommandSyntaxException {
        PositionTest test = positionTest(helper);
        ServerPlayer player = test.player();
        helper.setBlock(2, 1, 1, Blocks.STONE);
        helper.setBlock(2, 2, 1, Blocks.STONE);
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        Vec3 insideWall = helper.absoluteVec(new Vec3(2.5, 1, 1.5));

        try {
            execute(player, "fly noclip true");
            player.setPos(start);
            player.move(MoverType.PLAYER, insideWall.subtract(start));
            helper.assertTrue(player.position().distanceToSqr(insideWall) > 0.01,
                    "The wall must block movement without flight");

            execute(player, "fly");
            moveFrom(helper, player, test.channel(), start, insideWall);
            helper.assertTrue(player.position().distanceToSqr(insideWall) < 0.01,
                    "With noclip enabled, the server must accept movement into the stone wall");
            helper.assertFalse(player.isInWall(), "Noclip must suppress damage from suffocating in the wall");

            player.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(new Abilities()));
            helper.assertFalse(ServerFlying.isNoclipActive(player), "Ending active flight must restore collision");
            helper.assertTrue(player.level().noBlockCollision(player, player.getBoundingBox()),
                    "Ending active flight inside a wall must move the player out of the wall");
            player.setPos(start);
            player.move(MoverType.PLAYER, insideWall.subtract(start));
            helper.assertTrue(player.position().distanceToSqr(insideWall) > 0.01,
                    "The wall must block movement after the player stops flying");
            execute(player, "fly");
            helper.assertFalse(player.hasAttached(ServerFlying.ACTIVE_NOCLIP), "Disabling flight must clear noclip sync");
        } finally {
            execute(player, "fly noclip default");
        }
        helper.succeed();
    }

    @GameTest
    public void globalNoclipLockSafelyRestoresCollision(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        CommandSourceStack console = player.level().getServer().createCommandSourceStack();
        helper.setBlock(2, 1, 1, Blocks.STONE);
        helper.setBlock(2, 2, 1, Blocks.STONE);
        helper.setBlock(1, 0, 1, Blocks.STONE);
        Vec3 insideWall = helper.absoluteVec(new Vec3(2.5, 1, 1.5));
        try {
            execute(player, "fly");
            execute(player, "fly noclip true");
            player.setPos(insideWall);
            execute(console, "fly noclip global false force");
            helper.assertFalse(ServerFlying.isNoclipActive(player), "The global lock must turn noclip off");
            helper.assertTrue(player.getAbilities().flying, "Turning off noclip must preserve flight");
            helper.assertTrue(player.level().noBlockCollision(player, player.getBoundingBox()),
                    "Turning off noclip inside a wall must move the player into clear space");
            helper.assertTrue(player.position().distanceTo(insideWall) <= 8,
                    "A nearby supported landing must take priority over world spawn");
        } finally {
            execute(console, "fly noclip global force false");
            execute(player, "fly noclip default");
        }
        helper.succeed();
    }

    @GameTest
    public void safeNoclipExitFollowsPersonalAndGlobalSettings(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        CommandSourceStack console = player.level().getServer().createCommandSourceStack();
        helper.setBlock(2, 1, 1, Blocks.STONE);
        helper.setBlock(2, 2, 1, Blocks.STONE);
        helper.setBlock(1, 0, 1, Blocks.STONE);
        Vec3 insideWall = helper.absoluteVec(new Vec3(2.5, 1, 1.5));
        try {
            execute(player, "fly");
            execute(player, "fly noclip true");
            execute(console, "fly safeExit global true");
            execute(player, "fly safeExit false");
            player.setPos(insideWall);
            player.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(new Abilities()));
            helper.assertFalse(ServerFlying.isNoclipActive(player), "Stopping flight must still restore collision");
            helper.assertValueEqual(player.position(), insideWall, "A personal opt-out must prevent relocation on landing");

            Abilities startFlying = new Abilities();
            startFlying.flying = true;
            player.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(startFlying));
            execute(console, "fly safeExit global force true");
            rejects(helper, player.createCommandSourceStack(), "fly safeExit false");
            rejects(helper, player.createCommandSourceStack(), "fly safeExit default");
            helper.assertTrue(status(player).contains("Safe noclip exit: enabled (global lock)"),
                    "Status must show the effective safe exit lock");
            execute(player, "fly noclip false");
            helper.assertTrue(player.level().noBlockCollision(player, player.getBoundingBox()),
                    "A global lock must relocate the player when they turn off noclip");

            execute(console, "fly safeExit global force false");
            helper.assertTrue(status(player).contains("Safe noclip exit: disabled (personal setting)"),
                    "Unlocking must restore the saved personal opt-out");
            execute(player, "fly safeExit default");
            helper.assertTrue(status(player).contains("Safe noclip exit: enabled (global default)"),
                    "Clearing the override must restore the global default");
            execute(player, "fly safeExit true");
            execute(console, "fly safeExit global false force");
            execute(player, "fly noclip true");
            player.setPos(insideWall);
            execute(player, "fly");
            helper.assertFalse(player.getAbilities().mayfly, "Turning off flight must still revoke flight");
            helper.assertValueEqual(player.position(), insideWall, "A forced opt-out must prevent relocation");
        } finally {
            execute(console, "fly safeExit global true force");
            execute(console, "fly safeExit global force false");
            execute(player, "fly safeExit default");
            execute(player, "fly noclip default");
        }
        helper.succeed();
    }

    @GameTest
    public void globalSpeedLimitAppliesToOnlineAndReturningPlayers(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        MinecraftServer server = original.level().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        try {
            execute(original, "fly");
            execute(original, "fly speed 8");
            rejects(helper, original.createCommandSourceStack(), "fly maxSpeed 3");
            execute(console, "fly maxSpeed 3");
            helper.assertValueEqual(original.getAbilities().getFlyingSpeed(), 0.05f * 3, "Online speed must be capped");
            rejects(helper, original.createCommandSourceStack(), "fly speed 4");
            server.getPlayerList().remove(original);
            ServerPlayer returned = reconnect(helper, original);
            helper.assertValueEqual(returned.getAbilities().getFlyingSpeed(), 0.05f * 3, "Saved speed must be capped on login");
            execute(console, "fly maxSpeed 10");
            helper.assertValueEqual(returned.getAbilities().getFlyingSpeed(), 0.05f * 8,
                    "Raising the cap must restore the saved speed");
        } finally {
            execute(console, "fly maxSpeed 100");
        }
        helper.succeed();
    }

    @GameTest
    public void restrictedDimensionPausesAndResumesFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerLevel overworld = player.level();
        MinecraftServer server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        CommandSourceStack console = server.createCommandSourceStack();
        Vec3 original = player.position();
        try {
            execute(player, "fly");
            execute(player, "fly speed 3");
            rejects(helper, player.createCommandSourceStack(), "fly dimension minecraft:the_nether false");
            execute(console, "fly dimension minecraft:the_nether false");
            player.teleport(new TeleportTransition(nether, new Vec3(0.5, 80, 0.5), Vec3.ZERO, 0, 0,
                    TeleportTransition.DO_NOTHING));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertFalse(player.getAbilities().mayfly, "Entering the disabled dimension must suspend flight");
            helper.assertTrue(status(player).contains("Server Flying: paused"), "Paused flight must appear in status");
            player.teleport(new TeleportTransition(overworld, original, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertTrue(player.getAbilities().flying, "Returning to an allowed dimension must resume flight");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 3, "Resuming must restore speed");
        } finally {
            execute(console, "fly dimension minecraft:the_nether true");
        }
        helper.succeed();
    }

    @GameTest
    public void operatorsCanManageAnotherPlayersFlight(GameTestHelper helper) throws CommandSyntaxException {
        PositionTest test = positionTest(helper, "ManagedFly");
        ServerPlayer player = test.player();
        CommandSourceStack console = player.level().getServer().createCommandSourceStack();
        RconConsoleSource rcon = new RconConsoleSource(player.level().getServer());
        rejects(helper, player.createCommandSourceStack(), "fly player ManagedFly true");
        execute(console, "fly player ManagedFly true");
        helper.assertTrue(player.getAbilities().mayfly, "The target must be able to take off");
        helper.assertFalse(player.getAbilities().flying, "Admin enable should leave a grounded player on the ground");
        execute(rcon.createCommandSourceStack(), "fly player ManagedFly");
        helper.assertTrue(rcon.getCommandResponse().contains("ManagedFly: enabled (grounded)"),
                "Target status must describe the requested player");
        execute(console, "fly player ManagedFly false");
        helper.assertFalse(player.getAbilities().mayfly, "Admin disable must remove survival flight");

        player.setGameMode(GameType.CREATIVE);
        execute(console, "fly player ManagedFly true");
        execute(console, "fly player ManagedFly false");
        helper.assertTrue(player.getAbilities().mayfly, "Admin disable must preserve native creative flight");
        helper.succeed();
    }

    @GameTest
    public void temporaryFlightSurvivesReconnectAndExpiresWithSlowFall(GameTestHelper helper)
            throws CommandSyntaxException, IOException {
        PositionTest test = positionTest(helper, "TimedFly");
        ServerPlayer player = test.player();
        MinecraftServer server = player.level().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        FlyConfig config = ServerFlying.config();
        try {
            execute(console, "fly permissions set fly 2");
            execute(console, "fly permissions set speed 2");
            helper.assertFalse(clientHasFlyCommand(player), "An ordinary player must need a grant for flight");
            rejects(helper, console, "fly player TimedFly true");
            rejects(helper, console, "fly player TimedFly grant 31d");
            execute(console, "fly player TimedFly grant 10m slowFall");
            RconConsoleSource rcon = new RconConsoleSource(server);
            execute(rcon.createCommandSourceStack(), "fly player TimedFly grant");
            helper.assertTrue(rcon.getCommandResponse().contains("temporary flight left (slow falling: enabled)"),
                    "Grant status must remain available without submitting a new duration");
            helper.assertTrue(clientHasFlyCommand(player), "The grant must expose /fly to the target's client");
            execute(player.createCommandSourceStack(), "fly");
            rejects(helper, player.createCommandSourceStack(), "fly speed 2");
            server.getPlayerList().remove(player);
            ServerPlayer returned = reconnect(helper, player);
            helper.assertTrue(returned.getAbilities().flying, "An unexpired grant must restore flight after reconnect");

            execute(console, "fly player TimedFly grant revoke");
            helper.assertFalse(returned.getAbilities().mayfly, "Revoking a grant must stop temporary flight immediately");
            helper.assertFalse(clientHasFlyCommand(returned), "Revocation must refresh command access");
            execute(console, "fly player TimedFly grant 1m slowFall");
            execute(returned.createCommandSourceStack(), "fly");
            returned.setOnGround(false);
            config.setFlightGrant(returned.getUUID(), new FlyConfig.FlightGrant(System.currentTimeMillis() - 1, true));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertFalse(returned.getAbilities().mayfly, "Expiration must remove temporary flight");
            helper.assertTrue(returned.hasEffect(MobEffects.SLOW_FALLING), "Airborne expiration must grant optional slow falling");
            helper.assertFalse(clientHasFlyCommand(returned), "Expiration must refresh command access");
            helper.assertTrue(config.flightGrant(returned.getUUID()) == null, "Expired grant must be removed");

            execute(console, "fly permissions set fly 0");
            execute(returned.createCommandSourceStack(), "fly");
            config.setFlightGrant(returned.getUUID(), new FlyConfig.FlightGrant(System.currentTimeMillis() - 1, true));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertTrue(returned.getAbilities().flying, "Expiration must preserve independently permitted flight");
        } finally {
            config.setFlightGrant(player.getUUID(), null);
            execute(console, "fly permissions set fly 0");
            execute(console, "fly permissions set speed 0");
        }
        helper.succeed();
    }

    @GameTest
    public void speedPresetsApplyAcrossDimensionLimits(GameTestHelper helper) throws CommandSyntaxException, IOException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerLevel overworld = player.level();
        MinecraftServer server = overworld.getServer();
        ServerLevel nether = server.getLevel(Level.NETHER);
        CommandSourceStack console = server.createCommandSourceStack();
        Vec3 original = player.position();
        try {
            execute(player, "fly speed preset save travel 5");
            rejects(helper, player.createCommandSourceStack(), "fly speed preset use travel");
            rejects(helper, player.createCommandSourceStack(), "fly maxSpeed dimension minecraft:the_nether 2");
            execute(console, "fly permissions set dimensionSpeed 0");
            rejects(helper, player.createCommandSourceStack(), "fly maxSpeed");
            rejects(helper, player.createCommandSourceStack(), "fly maxSpeed 2");
            execute(player.createCommandSourceStack(), "fly maxSpeed dimension minecraft:the_nether 2");
            execute(console, "fly permissions set dimensionSpeed 2");
            execute(player, "fly");
            execute(player, "fly speed preset use travel");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 5, "Apply the saved multiplier");
            player.teleport(new TeleportTransition(nether, new Vec3(0.5, 80, 0.5), Vec3.ZERO, 0, 0,
                    TeleportTransition.DO_NOTHING));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 2, "Cap the multiplier in the Nether");
            rejects(helper, player.createCommandSourceStack(), "fly speed 3");
            execute(player, "fly speed preset use travel");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 2, "Presets must respect dimension limits");
            execute(console, "fly maxSpeed 1");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f, "Apply the lower server limit");
            RconConsoleSource rcon = new RconConsoleSource(server);
            execute(rcon.createCommandSourceStack(), "fly maxSpeed dimension minecraft:the_nether");
            helper.assertTrue(rcon.getCommandResponse().contains("2.0x (effective maximum 1.0x)"),
                    "The dimension query must show the configured cap and the lower effective cap");
            helper.assertTrue(status(player).contains("server maximum 1.0x")
                            && status(player).contains("2.0x (effective maximum 1.0x)"),
                    "Player status must distinguish the server and dimension caps");
            execute(console, "fly maxSpeed 100");
            player.teleport(new TeleportTransition(overworld, original, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(server);
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 5, "Restore the saved speed on return");
            execute(player, "fly speed preset remove travel");
            rejects(helper, player.createCommandSourceStack(), "fly speed preset use travel");
        } finally {
            execute(console, "fly maxSpeed dimension minecraft:the_nether default");
            execute(console, "fly maxSpeed 100");
            execute(console, "fly permissions set dimensionSpeed 2");
            ServerFlying.config().setPreset(player.getUUID(), "travel", null);
        }
        helper.succeed();
    }

    @GameTest
    public void actionBarUsesLocalizedFlightStateAndClearsOnDisable(GameTestHelper helper)
            throws CommandSyntaxException {
        PositionTest test = positionTest(helper);
        ServerPlayer player = test.player();
        setClientLanguage(player, "zh_cn");
        execute(player, "fly");
        execute(player, "fly speed 2");
        execute(player, "fly actionBar true");
        helper.assertTrue(overlayMessages(test).stream().anyMatch(text -> text.contains("飞行：正在飞行 · 2.0 倍")),
                "The vanilla action bar packet must contain the localized state and speed");
        execute(player, "fly actionBar");
        helper.assertTrue(overlayMessages(test).isEmpty(), "Querying the action bar must not clear its message");
        execute(player, "fly actionBar false");
        helper.assertValueEqual(overlayMessages(test), List.of(""), "Turning off the action bar must clear its message");
        helper.succeed();
    }

    private static List<String> overlayMessages(PositionTest test) {
        test.channel().runPendingTasks();
        List<String> messages = new ArrayList<>();
        for (Object packet = test.channel().readOutbound(); packet != null; packet = test.channel().readOutbound()) {
            if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) {
                messages.add(chat.content().getString());
            }
        }
        return messages;
    }

    @GameTest
    public void individualPermissionsAndStatus(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        CommandSourceStack console = player.level().getServer().createCommandSourceStack();
        UUID playerId = player.getUUID();
        Set<String> denied = new HashSet<>();
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> permission) {
                return playerId.equals(context.uuid()) && denied.contains(permission.key().toString())
                        ? permission.cast(false) : null;
            }
        });
        try {
            execute(player, "fly");
            execute(player, "fly speed 3");
            execute(player, "fly fallDamage true");
            execute(console, "fly noclip global true force");
            String status = status(player);
            helper.assertTrue(status.contains("Server Flying: flying") && status.contains("Speed: 3.0x"),
                    "Status must report the current state and speed");
            helper.assertTrue(status.contains("Fall damage: enabled (personal setting)")
                            && status.contains("Noclip: enabled (global lock), active")
                            && status.contains("Instant stop: disabled (global default)"),
                    "Status must identify personal, default, and locked settings");

            rejects(helper, player.createCommandSourceStack(), "fly permissions set speed 2");
            execute(console, "fly permissions set speed 2");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f,
                    "Restricting speed to operators must apply immediately");
            helper.assertTrue(ServerFlying.isNoclipActive(player), "Restricting speed must leave noclip available");
            execute(console, "fly permissions set noclip 2");
            helper.assertFalse(ServerFlying.isNoclipActive(player), "Restricting noclip must apply immediately");
            helper.assertTrue(player.getAbilities().flying, "Feature restrictions must leave flight available");
            execute(console, "fly permissions set speed 0");
            execute(console, "fly permissions set noclip 0");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f * 3,
                    "Reopening speed permission must restore the saved speed");

            denied.add("serverflying:speed");
            denied.add("serverflying:noclip");
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(player.level().getServer());
            helper.assertTrue(player.getAbilities().flying, "Feature permissions must leave basic flight available");
            helper.assertValueEqual(player.getAbilities().getFlyingSpeed(), 0.05f, "Denied speed must revert to normal");
            helper.assertFalse(ServerFlying.isNoclipActive(player), "A forced setting must respect the noclip permission");
            rejects(helper, player.createCommandSourceStack(), "fly speed 2");
            execute(console, "fly noclip global force false");
            rejects(helper, player.createCommandSourceStack(), "fly noclip true");

            denied.add("serverflying:fly");
            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick(player.level().getServer());
            helper.assertFalse(player.getAbilities().mayfly, "Denying base flight must revoke active flight");
            rejects(helper, player.createCommandSourceStack(), "fly");
        } finally {
            denied.clear();
            execute(console, "fly permissions set speed 0");
            execute(console, "fly permissions set noclip 0");
            execute(console, "fly noclip global false force");
            execute(console, "fly noclip global force false");
            execute(player, "fly fallDamage default");
        }
        helper.succeed();
    }

    private static String status(ServerPlayer player) throws CommandSyntaxException {
        StringBuilder output = new StringBuilder();
        execute(player.createCommandSourceStack().withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.append(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        }), "fly status");
        return output.toString();
    }

    @GameTest
    public void respawnKeepsFlightAvailableAndRestoresSpeed(GameTestHelper helper) throws CommandSyntaxException {
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer original = join(helper, new GameProfile(UUID.randomUUID(), "FlyTest"), Optional.empty(), connection);
        original.setGameMode(GameType.SURVIVAL);
        execute(original, "fly");
        execute(original, "fly speed 3");
        helper.assertTrue(original.getAbilities().flying, "The player must be flying before death");
        original.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        original.kill(original.level());
        helper.assertTrue(original.isDeadOrDying(), "The player must die before the respawn request");
        original.connection.handleClientCommand(new ServerboundClientCommandPacket(
                ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        ServerPlayer respawned = original.connection.player;
        cleanup(helper, respawned);
        helper.assertTrue(respawned != original, "The respawn request must replace the dead player");
        helper.assertTrue(respawned.getAbilities().mayfly, "Respawning must keep the flight toggle enabled");
        helper.assertFalse(respawned.getAbilities().flying, "A player who died in flight must respawn grounded");
        helper.assertValueEqual(respawned.getAbilities().getFlyingSpeed(), 0.05f * 3, "Respawning must restore mod speed");

        channel.runPendingTasks();
        boolean sawRespawn = false;
        ClientboundPlayerAbilitiesPacket abilitiesAfterRespawn = null;
        for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
            if (packet instanceof ClientboundRespawnPacket) {
                sawRespawn = true;
            } else if (sawRespawn && packet instanceof ClientboundPlayerAbilitiesPacket abilities) {
                abilitiesAfterRespawn = abilities;
            }
        }
        helper.assertTrue(abilitiesAfterRespawn != null && abilitiesAfterRespawn.canFly()
                        && !abilitiesAfterRespawn.isFlying() && abilitiesAfterRespawn.getFlyingSpeed() == 0.05f * 3,
                "The client must receive flight permission and speed without active flight after respawn");

        Abilities takeoff = new Abilities();
        takeoff.flying = true;
        respawned.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(takeoff));
        helper.assertTrue(respawned.getAbilities().flying, "The player must be able to take off after respawn");
        execute(respawned, "fly");
        helper.assertFalse(respawned.getAbilities().mayfly, "The first toggle after respawn must disable flight");
        helper.assertValueEqual(respawned.getAbilities().getFlyingSpeed(), 0.05f,
                "Disabling flight after respawn must restore the original speed");
        helper.succeed();
    }

    @GameTest
    public void respawnKeepsGroundedAndDisabledFlightStates(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        execute(original, "fly");
        execute(original, "fly speed 2");
        original.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(new Abilities()));
        original.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        original.kill(original.level());
        original.connection.handleClientCommand(new ServerboundClientCommandPacket(
                ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        ServerPlayer grounded = original.connection.player;
        cleanup(helper, grounded);
        helper.assertTrue(grounded != original, "The grounded player must have respawned");
        helper.assertTrue(grounded.getAbilities().mayfly, "Grounded players must retain their flight toggle");
        helper.assertFalse(grounded.getAbilities().flying, "Grounded players must stay grounded after respawn");
        helper.assertValueEqual(grounded.getAbilities().getFlyingSpeed(), 0.1f, "Grounded players must keep mod speed");

        execute(grounded, "fly");
        grounded.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        grounded.kill(grounded.level());
        grounded.connection.handleClientCommand(new ServerboundClientCommandPacket(
                ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        ServerPlayer disabled = grounded.connection.player;
        cleanup(helper, disabled);
        helper.assertTrue(disabled != grounded, "The player with flight off must have respawned");
        helper.assertFalse(disabled.getAbilities().mayfly || disabled.getAbilities().flying,
                "Respawning must leave disabled flight off");
        helper.succeed();
    }

    @GameTest
    public void reconnectRestoresSavedFlight(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer original = player(helper, GameType.SURVIVAL);
        execute(original, "fly");
        execute(original, "fly speed 2");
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
            execute(console, "fly permissions set fly 2");
            ServerPlayer denied = reconnect(helper, original);
            helper.assertFalse(denied.getAbilities().mayfly, "A saved toggle must not bypass current restrictions");
            server.getPlayerList().remove(denied);
        } finally {
            execute(console, "fly permissions set fly 0");
        }
        helper.assertFalse(reconnect(helper, original).getAbilities().mayfly, "A denied toggle must be cleared");
        helper.succeed();
    }

    @GameTest
    public void consoleFlightReportsAnError(GameTestHelper helper) {
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        rejects(helper, console, "fly");
        rejects(helper, console, "fly speed 2");
        helper.succeed();
    }

    @GameTest
    public void fallDamageFollowsPersonalAndForcedGlobalSettings(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ServerPlayer other = player(helper, GameType.SURVIVAL);
        CommandSourceStack ordinary = player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.ALL));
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
            execute(ordinary, "fly fallDamage true");
            execute(console, "fly fallDamage global false force");
            execute(ordinary, "fly fallDamage");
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
            config.setServerLanguage("ko_kr");
            config.setPlayerLanguage(player, "ja_jp");
            config = new FlyConfig(path);
            helper.assertValueEqual(config.serverLanguage(), "ko_kr", "Console language must survive config reload");
            helper.assertValueEqual(config.playerLanguage(player), "ja_jp", "Player language must survive config reload");
            config.setServerLanguage(null);
            config.setPlayerLanguage(player, null);
            config = new FlyConfig(path);
            helper.assertTrue(config.serverLanguage() == null && config.playerLanguage(player) == null,
                    "Reset language defaults must survive config reload");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.FLY), 0, "Flight must be public by default");
            helper.assertTrue(config.playerValue(FlightOption.SAFE_EXIT, player), "Safe noclip exit must default to on");
            helper.assertFalse(Files.readString(path).contains("bypassMovementChecks"),
                    "New configurations must omit the obsolete movement check option");
            Files.writeString(path, """
                    operatorsOnly=true
                    speedOperatorsOnly=true
                    """);
            config = new FlyConfig(path);
            for (FlightPermission permission : FlightPermission.values()) {
                helper.assertValueEqual(config.permissionLevel(permission), permission.defaultLevel,
                        "Old unqualified keys must have no effect");
            }
            Files.writeString(path, """
                    bypassMovementChecks=true
                    permissions.fly.operatorsOnly=true
                    permissions.speed.operatorsOnly=true
                    permissions.speed.level=3
                    permissions.noclip.operatorsOnly=false
                    permissions.list.level=1
                    permissions.set.level=4
                    translucentView=true
                    forceTranslucentView=true
                    """);
            config = new FlyConfig(path);
            helper.assertTrue(config.isForced(FlightOption.TRANSLUCENT_VIEW)
                            && config.playerValue(FlightOption.TRANSLUCENT_VIEW, player),
                    "The global lock and value for Translucent View must load from the config");
            config.setPlayerValue(FlightOption.TRANSLUCENT_VIEW, player, false);
            config.setGlobalValue(FlightOption.TRANSLUCENT_VIEW, true, false);
            helper.assertFalse(new FlyConfig(path).playerValue(FlightOption.TRANSLUCENT_VIEW, player),
                    "The personal Translucent View setting must persist after the global lock is lifted");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.FLY), 0,
                    "Obsolete operator restrictions must be ignored");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.SPEED), 3,
                    "The configured speed permission level must be read");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.NOCLIP), 0,
                    "Without a level setting, noclip must default to public");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.LIST), 1,
                    "The list level must be read independently");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.MANAGE), 2,
                    "The obsolete editing key must not override the default of OP level 2");
            config.setPermissionLevel(FlightPermission.MANAGE, 3);
            config.setPermissionLevel(FlightPermission.FLY, 2);
            config.setMaxSpeed(3.5f);
            helper.assertFalse(Files.readString(path).contains("bypassMovementChecks"),
                    "Saving the configuration must drop the obsolete movement check option");
            config.setDimensionAllowed(Level.NETHER.identifier(), false);
            config = new FlyConfig(path);
            helper.assertValueEqual(config.permissionLevel(FlightPermission.MANAGE), 3,
                    "The editing level must survive reload");
            helper.assertValueEqual(config.permissionLevel(FlightPermission.FLY), 2, "Flight access must survive reload");
            helper.assertTrue(Files.readString(path).contains("permissions.speed.level=3")
                            && Files.readString(path).contains("permissions.manage.level=3"),
                    "Saving must persist the configured permission levels");
            helper.assertValueEqual(config.maxSpeed(), 3.5f, "The speed cap must survive reload");
            helper.assertFalse(config.allowsDimension(Level.NETHER.identifier()), "The dimension restriction must persist");
            helper.assertTrue(config.allowsDimension(Level.OVERWORLD.identifier()), "Unlisted dimensions must allow flight");
            helper.assertFalse(config.playerValue(FlightOption.FALL_DAMAGE, player),
                    "Old settings files must preserve default fall immunity");
            helper.assertFalse(config.playerValue(FlightOption.NOCLIP, player), "Noclip must be disabled by default");
            config.setPlayerValue(FlightOption.NOCLIP, player, true);
            helper.assertTrue(new FlyConfig(path).playerValue(FlightOption.NOCLIP, player), "Personal noclip settings must persist");
            config.setPlayerValue(FlightOption.FALL_DAMAGE, player, false);
            config.setGlobalValue(FlightOption.FALL_DAMAGE, true, true);
            config.setGlobalValue(FlightOption.NOCLIP, false, true);
            config.setPlayerValue(FlightOption.INSTANT_STOP, player, false);
            config.setGlobalValue(FlightOption.INSTANT_STOP, true, true);
            config.setPlayerValue(FlightOption.SAFE_EXIT, player, false);
            config.setGlobalValue(FlightOption.SAFE_EXIT, true, true);
            config.setPermissionLevel(FlightPermission.FLY, 0);
            config = new FlyConfig(path);
            helper.assertValueEqual(config.permissionLevel(FlightPermission.FLY), 0, "Public access must survive reload");
            helper.assertTrue(config.isForced(FlightOption.SAFE_EXIT) && config.playerValue(FlightOption.SAFE_EXIT, player),
                    "The safety setting must retain its global lock after reload");
            config.setGlobalValue(FlightOption.SAFE_EXIT, true, false);
            helper.assertFalse(new FlyConfig(path).playerValue(FlightOption.SAFE_EXIT, player),
                    "The safety setting must retain the saved personal override after unlocking");
            helper.assertTrue(config.isForced(FlightOption.FALL_DAMAGE) && config.playerValue(FlightOption.FALL_DAMAGE, player),
                    "The global lock must survive reload");
            helper.assertTrue(config.isForced(FlightOption.NOCLIP) && !config.playerValue(FlightOption.NOCLIP, player), "The forced global noclip value must survive reload");
            helper.assertTrue(config.isForced(FlightOption.INSTANT_STOP)
                    && config.playerValue(FlightOption.INSTANT_STOP, player), "Instant stop must preserve its lock on reload");
            config.setGlobalValue(FlightOption.INSTANT_STOP, true, false);
            helper.assertFalse(new FlyConfig(path).playerValue(FlightOption.INSTANT_STOP, player),
                    "Unlocking instant stop must restore the saved override after reload");
            config.setGlobalValue(FlightOption.FALL_DAMAGE, true, false);
            config.setGlobalValue(FlightOption.NOCLIP, false, false);
            helper.assertTrue(new FlyConfig(path).playerValue(FlightOption.NOCLIP, player), "Unlocking must restore saved personal noclip settings");
            helper.assertFalse(new FlyConfig(path).playerValue(FlightOption.FALL_DAMAGE, player),
                    "A saved personal override must survive the lock");
            config.setPlayerValue(FlightOption.FALL_DAMAGE, player, null);
            config.setPlayerValue(FlightOption.NOCLIP, player, null);
            helper.assertFalse(new FlyConfig(path).playerValue(FlightOption.NOCLIP, player), "Clearing a noclip override must restore the global value");
            helper.assertTrue(new FlyConfig(path).playerValue(FlightOption.FALL_DAMAGE, player),
                    "Clearing an override must restore the global default");
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(directory);
        }
        helper.succeed();
    }

    @GameTest
    public void groupWhitelistAndBlacklistControlFlightAccess(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer alice = player(helper, GameType.SURVIVAL, new GameProfile(UUID.randomUUID(), "GroupAlice"));
        ServerPlayer bob = player(helper, GameType.SURVIVAL, new GameProfile(UUID.randomUUID(), "GroupBob"));
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        if (ServerFlying.config().groupExists("trusted")) {
            // A previous failed run of this test may have left the group behind; start from a clean slate.
            execute(console, "fly group delete trusted");
        }
        try {
            execute(console, "fly group create trusted");
            rejects(helper, console, "fly group create trusted");
            execute(console, "fly group add trusted " + alice.getGameProfile().name());
            rejects(helper, console, "fly group add trusted " + alice.getGameProfile().name());

            // A blacklisted player cannot (re)start flight, and an already-flying one is disabled immediately.
            execute(console, "fly group blacklist trusted");
            rejects(helper, alice.createCommandSourceStack(), "fly true");
            execute(bob, "fly true");
            helper.assertTrue(ServerFlying.flightMovementLimitSquared(bob, 1f) > 1f,
                    "An unlisted player must be unaffected by another group's blacklist");
            execute(console, "fly group blacklist off");
            execute(alice, "fly true");
            helper.assertTrue(ServerFlying.flightMovementLimitSquared(alice, 1f) > 1f,
                    "Alice must be able to fly once the blacklist is lifted");
            execute(console, "fly group blacklist trusted");
            helper.assertValueEqual(ServerFlying.flightMovementLimitSquared(alice, 1f), 1f,
                    "A blacklisted player must immediately lose the expanded flight movement bound");
            helper.assertTrue(ServerFlying.flightMovementLimitSquared(bob, 1f) > 1f,
                    "An unlisted player's flight must be unaffected by another group's blacklist");

            // Whitelist: only members of the group may fly.
            execute(console, "fly group blacklist off");
            execute(bob, "fly false");
            execute(console, "fly group whitelist trusted");
            execute(alice, "fly true");
            helper.assertTrue(ServerFlying.flightMovementLimitSquared(alice, 1f) > 1f,
                    "A whitelisted player must keep flight access");
            rejects(helper, bob.createCommandSourceStack(), "fly true");

            execute(console, "fly group remove trusted " + alice.getGameProfile().name());
            rejects(helper, console, "fly group remove trusted " + alice.getGameProfile().name());
            helper.assertValueEqual(ServerFlying.flightMovementLimitSquared(alice, 1f), 1f,
                    "Removing the last member must enforce an empty whitelist");
        } finally {
            execute(console, "fly group blacklist off");
            execute(console, "fly group whitelist off");
            if (ServerFlying.config().groupExists("trusted")) {
                execute(console, "fly group delete trusted");
            }
        }
        execute(alice, "fly true");
        execute(bob, "fly true");
        helper.assertTrue(ServerFlying.flightMovementLimitSquared(alice, 1f) > 1f
                        && ServerFlying.flightMovementLimitSquared(bob, 1f) > 1f,
                "Clearing the group restrictions must restore flight access for everyone");
        helper.succeed();
    }

    @GameTest
    public void verticalSpeedMultiplierScalesAscentIndependently(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL, new GameProfile(UUID.randomUUID(), "VerticalFly"));
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        execute(player, "fly");
        execute(player, "fly speed horizontal 10");
        try {
            float baseline = ServerFlying.flightMovementLimitSquared(player, 1f);
            rejects(helper, player.createCommandSourceStack(), "fly speed vertical global 3");
            execute(console, "fly speed vertical global 3");
            float scaled = ServerFlying.flightMovementLimitSquared(player, 1f);
            helper.assertTrue(scaled > baseline, "Raising the vertical speed multiplier must expand the flight movement bound");

            execute(console, "fly speed vertical global 1");
            helper.assertValueEqual(ServerFlying.flightMovementLimitSquared(player, 1f), baseline,
                    "Resetting the vertical speed multiplier must restore the original bound");

            rejects(helper, console, "fly speed vertical global 0.05");
            rejects(helper, console, "fly speed vertical global 11");
        } finally {
            execute(console, "fly speed vertical global 1");
            execute(player, "fly speed horizontal default");
        }
        helper.succeed();
    }

    @GameTest
    public void reloadCommandAppliesDiskChangesWithoutRestart(GameTestHelper helper) throws CommandSyntaxException, IOException {
        ServerPlayer player = player(helper, GameType.SURVIVAL, new GameProfile(UUID.randomUUID(), "ReloadFly"));
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack console = server.createCommandSourceStack();
        rejects(helper, player.createCommandSourceStack(), "fly reload");

        Path path = FabricLoader.getInstance().getConfigDir().resolve("serverflying.properties");
        String original = Files.readString(path);
        try {
            execute(console, "fly maxSpeed 7.5");
            helper.assertValueEqual(ServerFlying.config().maxSpeed(), 7.5f,
                    "Setting the max speed through the command must update the live configuration");

            Files.writeString(path, Files.readString(path).replace("maxSpeed=7.5", "maxSpeed=42.0"));
            helper.assertValueEqual(ServerFlying.config().maxSpeed(), 7.5f,
                    "Editing the file directly must not affect the running server before a reload");

            execute(console, "fly reload");
            helper.assertValueEqual(ServerFlying.config().maxSpeed(), 42.0f,
                    "/fly reload must apply settings edited on disk without restarting the server");
        } finally {
            Files.writeString(path, original);
            execute(console, "fly reload");
        }
        helper.succeed();
    }

    @GameTest
    public void noclipMakesPlayersUnpushable(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer player = player(helper, GameType.SURVIVAL, new GameProfile(UUID.randomUUID(), "NoclipPushFly"));
        execute(player, "fly");
        try {
            helper.assertTrue(player.isPushable(), "A flying player without noclip must still be pushable by other entities");
            execute(player, "fly noclip true");
            helper.assertTrue(ServerFlying.isNoclipActive(player), "Noclip must be active while flying with it enabled");
            helper.assertFalse(player.isPushable(),
                    "A noclipping player must not be pushable, matching the suppressed block collision");
            execute(player, "fly noclip false");
            helper.assertTrue(player.isPushable(), "Turning off noclip must restore normal pushing");
            execute(player, "fly noclip true");
            execute(player, "fly");
            helper.assertTrue(player.isPushable(), "Ending flight must leave the player pushable again");
        } finally {
            execute(player, "fly noclip default");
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
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        return join(helper, profile, data, connection);
    }

    private static ServerPlayer join(GameTestHelper helper, GameProfile profile, Optional<CompoundTag> data,
            Connection connection) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, cookie.clientInformation());
        data.ifPresent(tag -> player.load(TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), tag)));
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        cleanup(helper, player);
        return player;
    }

    private static PositionTest positionTest(GameTestHelper helper) {
        return positionTest(helper, "FlyTest");
    }

    private static PositionTest positionTest(GameTestHelper helper, String name) {
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = join(helper, new GameProfile(UUID.randomUUID(), name), Optional.empty(), connection);
        player.setGameMode(GameType.SURVIVAL);
        return new PositionTest(player, channel);
    }

    private static void moveFrom(GameTestHelper helper, ServerPlayer player, EmbeddedChannel channel, Vec3 start,
            Vec3 target) {
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.connection.teleport(start.x, start.y, start.z, 0, 0);
        player.connection.resetPosition();
        channel.runPendingTasks();
        ClientboundPlayerPositionPacket teleport = null;
        for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
            if (packet instanceof ClientboundPlayerPositionPacket position) {
                teleport = position;
            }
        }
        helper.assertTrue(teleport != null, "The server must send a position packet before the movement test");
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                teleport.id(), start.x, start.y, start.z, 0, 0));
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(target, false, false));
    }

    private record PositionTest(ServerPlayer player, EmbeddedChannel channel) {
    }

    private static void setClientLanguage(ServerPlayer player, String language) {
        ClientInformation current = player.clientInformation();
        player.connection.handleClientInformation(new ServerboundClientInformationPacket(new ClientInformation(
                language, current.viewDistance(), current.chatVisibility(), current.chatColors(),
                current.modelCustomisation(), current.mainHand(), current.textFilteringEnabled(),
                current.allowsListing(), current.particleStatus())));
    }

    private static Component systemMessage(PositionTest test) {
        List<Component> messages = systemMessages(test);
        return messages.isEmpty() ? Component.empty() : messages.getLast();
    }

    private static List<Component> systemMessages(PositionTest test) {
        EmbeddedChannel channel = test.channel();
        channel.runPendingTasks();
        List<Component> messages = new ArrayList<>();
        for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
            if (packet instanceof ClientboundSystemChatPacket chat) {
                messages.add(chat.content());
            }
        }
        return messages;
    }

    private static void cleanup(GameTestHelper helper, ServerPlayer player) {
        helper.runBeforeTestEnd(() -> {
            if (helper.getLevel().getServer().getPlayerList().getPlayers().contains(player)) {
                helper.getLevel().getServer().getPlayerList().remove(player);
            }
        });
    }

    private static void execute(ServerPlayer player, String command) throws CommandSyntaxException {
        execute(player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.ALL)), command);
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
