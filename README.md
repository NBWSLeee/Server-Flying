<p align="center">
  <img src="./assets/server-flying.png" alt="Server Flying icon" width="160">
</p>

<h1 align="center">Server Flying</h1>

<p align="center">Minecraft fabric mod to support /fly on a fabric server.</p>

Server Flying adds `/fly` to Fabric servers. Players can toggle flight, adjust their speed, and control fall damage. Vanilla clients can join and use regular flight. Noclip, Translucent View, and instant stop require Server Flying on both the server and the player's client.

## Supported versions

| Minecraft | Mod version | Source branch | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- | --- | --- |
| 26.4 | `1.5.1+26.4` | [`26.4`](https://github.com/NBWSLeee/Server-Flying/tree/26.4) | 25+ | 0.20.1+ | 0.169.4+26.4 |

## Installation

1. Find your server's Minecraft version in the table and install the listed Java, Fabric Loader, and Fabric API versions.
2. Download the matching Server Flying JAR or build it from the matching source branch. [GitHub Releases](https://github.com/NBWSLeee/Server-Flying/releases) · [Build from source](#build-from-source)
3. Put the JAR in the server's `mods/` folder and restart the server.
4. Players who want to use `/fly noclip`, `/fly translucentView`, or `/fly instantStop` also need the matching Server Flying JAR and Fabric API in their Fabric client's `mods/` folder.

## Commands

Flight is available to everyone by default. Personal commands require `fly` access as well as the listed feature permission. See [Permissions](#permissions) for the default OP levels and how to change them.

| Command | Action | Permission keys |
| --- | --- | --- |
| `/fly` | Toggle your flight | `fly` |
| `/fly status` | Show your flight state, speeds, current dimension, settings, and permissions | `status` |
| `/fly language [language]` | Show or set your message language. Use `default` to follow your Minecraft language | `language` |
| `/fly language server [language]` | Show or set the console message language. Use `default` to restore English | `serverLanguage` |
| `/fly <speed>` | Set a speed multiplier from `0.1` up to the server limit while your flight is enabled. `1` is vanilla flight speed | `speed` |
| `/fly maxSpeed [limit]` | Show or set the server speed limit from `0.1` to `100` | `maxSpeed` |
| `/fly dimension <dimension> [true\|false]` | Show or set whether mod flight is allowed in that dimension | `dimension` |
| `/fly fallDamage [true\|false]` | Toggle or set your fall damage | `fallDamage` |
| `/fly fallDamage default` | Follow the server's fall damage setting | `fallDamage` |
| `/fly fallDamage global [true\|false]` | Toggle or set the server default | `fallDamageGlobal` |
| `/fly fallDamage global <true\|false> force` | Set the global value and lock it for all players | `fallDamageGlobal`, `fallDamageForce` |
| `/fly fallDamage global force <true\|false>` | Lock or unlock the current global value | `fallDamageForce` |
| `/fly noclip [true\|false]` | Toggle or set whether you can fly through blocks | `noclip` |
| `/fly noclip default` | Follow the server's noclip setting | `noclip` |
| `/fly noclip global [true\|false]` | Toggle or set the server default for noclip | `noclipGlobal` |
| `/fly noclip global <true\|false> force` | Set the global noclip value and lock it for all players | `noclipGlobal`, `noclipForce` |
| `/fly noclip global force <true\|false>` | Lock or unlock the current global noclip value | `noclipForce` |
| `/fly translucentView [true\|false]` | Toggle or set translucent terrain during your flight | `translucentView` |
| `/fly translucentView default` | Follow the server's Translucent View setting | `translucentView` |
| `/fly translucentView global [true\|false]` | Toggle or set the server default for Translucent View | `translucentViewGlobal` |
| `/fly translucentView global <true\|false> force` | Set the global value and lock it for all players | `translucentViewGlobal`, `translucentViewForce` |
| `/fly translucentView global force <true\|false>` | Lock or unlock the current global Translucent View value | `translucentViewForce` |
| `/fly instantStop [true\|false]` | Toggle or set instant stop for yourself | `instantStop` |
| `/fly instantStop default` | Follow the server's instant stop setting | `instantStop` |
| `/fly instantStop global [true\|false]` | Toggle or set the server default for instant stop | `instantStopGlobal` |
| `/fly instantStop global <true\|false> force` | Set the global instant stop value and lock it for all players | `instantStopGlobal`, `instantStopForce` |
| `/fly instantStop global force <true\|false>` | Lock or unlock the current global instant stop value | `instantStopForce` |
| `/fly safeExit [true\|false]` | Toggle or set safe noclip exit for yourself | `safeExit` |
| `/fly safeExit default` | Follow the server's safe noclip exit setting | `safeExit` |
| `/fly safeExit global [true\|false]` | Toggle or set the server default for safe noclip exit | `safeExitGlobal` |
| `/fly safeExit global <true\|false> force` | Set the global safe noclip exit value and lock it | `safeExitGlobal`, `safeExitForce` |
| `/fly safeExit global force <true\|false>` | Lock or unlock the current global safe noclip exit value | `safeExitForce` |
| `/fly permissions list` | List the current minimum OP levels | `list` |
| `/fly permissions set <feature> <level>` | Set a feature's minimum OP level from `0` to `4` | `manage` |

If `/fly` was enabled when you logged out, flight resumes when you reconnect if you have permission and the current dimension allows it. Changing game modes preserves `/fly` and its speed while you have permission. Death preserves your `/fly` toggle and saved speed. After respawning, double-tap Jump to take off again in a dimension that allows flight.

The speed limit applies immediately to online players and also applies when restoring a saved speed. Raising the limit lets players use their saved speed again, up to the new limit. To disable mod flight in the Nether, run `/fly dimension minecraft:the_nether false`. Flight pauses when you enter a disabled dimension and resumes when you return to an allowed one. You can turn off paused flight with `/fly`.

Fall damage is disabled by default while Server Flying grants flight. When enabled, normal fall damage applies after you stop flying even while `/fly` is still enabled.

Noclip is off by default. When enabled, you can fly through blocks while actively flying with `/fly`. When the camera enters a block during noclip, the client draws visible terrain at 25% opacity and hides the first-person block overlay. Your game mode and its interaction permissions still apply. Block collision resumes when you stop flying.

Translucent View is off by default. Use `/fly translucentView true` while flying to draw visible terrain at 25% opacity, even in open air. This setting works independently of noclip. With Translucent View off, terrain becomes translucent only when the camera enters a block during noclip. The client keeps drawing each chunk until its replacement is ready, so switching views does not blank the terrain.

Safe noclip exit is on by default. If a player is inside a block when noclip ends, the server looks for a nearby clear landing spot and falls back to the world's spawn if needed. Turning safe exit off restores collision at the player's current position.

Instant stop is off by default. While flying with `/fly`, releasing the direction keys stops horizontal drift immediately. Releasing the ascend or descend key stops vertical drift independently.

A global lock overrides personal settings and blocks personal changes for that setting. Unlocking restores previously saved personal overrides. `/fly status` shows whether each setting comes from a personal override, the global default, or a global lock.

Successful `global` commands for fall damage, noclip, Translucent View, instant stop, and safe noclip exit announce the result in chat to all online players. This includes setting the default, locking it, and unlocking it. Each player sees the message in their chosen language. The server console also shows the result, and RCON receives a reply when it runs the command. Personal changes send feedback to the player who made them.

## Languages

Server Flying localizes command feedback, status, errors, and global announcements for all 145 language codes in the Minecraft Java Edition 26.4 language menu. The server sends the translated messages to each player, including players on vanilla clients. Some regional variants share translations, and some dialect and novelty translations use approximate wording based on Minecraft terminology.

The permission list, edit confirmations, and permission errors from Server Flying use the recipient's selected language. Feature keys such as `list`, `manage`, and `translucentView` keep their command spelling so you can copy them into `/fly permissions set`.

| Audience | Set a language | Restore the default |
| --- | --- | --- |
| Your messages | `/fly language zh_cn` | `/fly language default` follows your Minecraft language and falls back to English if the code is unsupported. |
| Console and RCON | `/fly language server ja_jp` | `/fly language server default` restores English. |

Press Tab after `/fly language ` or `/fly language server ` to see the available codes. Running either command without a language shows the current language. Settings take effect immediately and persist across restarts.

## Permissions

Use `/fly permissions list` to see the current minimum OP level for every feature. Level `0` allows ordinary players. Levels `1` through `4` require the corresponding Minecraft OP level or higher. A Fabric permission provider can deny access per player or group. A grant from the provider still requires the configured minimum OP level.

| Feature keys | Default minimum OP level |
| --- | --- |
| `fly`, `speed`, `status`, `language` | 0 |
| `fallDamage`, `noclip`, `translucentView`, `instantStop`, `safeExit` | 0 |
| `maxSpeed`, `dimension`, `serverLanguage`, `list`, `manage` | 2 |
| `fallDamageGlobal`, `noclipGlobal`, `translucentViewGlobal`, `instantStopGlobal`, `safeExitGlobal` | 2 |
| `fallDamageForce`, `noclipForce`, `translucentViewForce`, `instantStopForce`, `safeExitForce` | 2 |

Viewing the list and editing permissions both default to OP level 2. Configure them separately with `list` and `manage`. For example, `/fly permissions set list 1` lets players with OP level 1 or higher view the list. `/fly permissions set manage 3` requires OP level 3 or higher for future edits, including changes to `manage` itself. Changes take effect immediately and are saved as `permissions.<feature>.level` in `config/serverflying.properties`.

Global settings and permission management can be accessed independently of personal flight. Changing an unlocked global value requires the feature's `Global` permission. Changing the lock alone requires its `Force` permission. Changing a locked value or setting and locking a value in the same command requires both permissions.

Server Flying checks Fabric nodes named `serverflying:<feature>` using the lowercase form of the key. For example, `translucentView` uses `serverflying:translucentview`. A global lock still respects each player’s access to flight features. Players below the personal `fallDamage` or `safeExit` level follow the server setting for that option.

## Server configuration

Permission levels, speed limits, dimension restrictions, fall damage, noclip, Translucent View, instant stop, safe noclip exit, and language preferences persist in `config/serverflying.properties`.

`maxSpeed` defaults to `100`. `disabledDimensions` is a comma-separated list of dimension IDs and defaults to empty. `noclip` sets the global default for flying through blocks, and `forceNoclip` locks that value for all players with noclip permission. Both default to `false`. `safeExit` defaults to `true`, and its global lock `forceSafeExit` defaults to `false`.

`translucentView` sets the global default for Translucent View, and `forceTranslucentView` locks that value. Both default to `false`.

The server automatically adjusts the movement limit for active `/fly` flight based on the approved speed and continues to check movement against that limit.

## Build from source

Check out the branch for the Minecraft version you want to build. For example, use these commands for Minecraft 26.4.

```sh
git clone --branch 26.4 https://github.com/NBWSLeee/Server-Flying.git
cd Server-Flying
./gradlew build
```

The build runs the server regression tests and writes the mod JAR to `build/libs/`. Use the JAR without the `-sources` suffix. You can also run `./gradlew runClient` to test in a local world.

## Publishing releases

1. Push the source changes and updated `mod_version` to the Minecraft version branch.
2. Open **Actions → Release / Publish → Run workflow**, select `master` as the workflow branch, and set `source_branch` to the Minecraft version branch. Use `release_tag` for a custom tag and `release_title` for a custom display title. Their defaults are the part of `mod_version` before `+` and `Server Flying` followed by the full `mod_version`, respectively. [Open the publish workflow](https://github.com/NBWSLeee/Server-Flying/actions/workflows/release-publish.yml)
3. In the web form, enter notes in `release_notes`. For multiline Markdown, start with `escaped:` and write `\n` for a line break or `\n\n` for a blank line. For example, paste `escaped:## Changes\n\n- First change\n- Second change` into the field. To include a literal `\n` in this format, type `\\n`. You can also set `release_notes_file` to the path of a Markdown file on the selected source branch, such as `CHANGELOG.md`. Leave both fields blank to generate notes automatically.
4. GitHub Actions builds and tests the JAR from the selected branch. It creates the tag at the tested commit or verifies that an existing tag points to it. It then publishes the JAR under **Assets** and sends the release to Telegram. [View published releases](https://github.com/NBWSLeee/Server-Flying/releases)

To publish notes from a local Markdown file without adding it to the repository, run the workflow with GitHub CLI. Replace the example tag and title with the ones you want to publish.

```sh
gh workflow run release-publish.yml --repo NBWSLeee/Server-Flying --ref master \
  -f source_branch=26.4 -f release_tag=v1.5.1 \
  -f 'release_title=Server Flying 1.5.1' -F release_notes=@./release-notes.md
```

The file keeps its Markdown line breaks. Use a blank line between paragraphs or a Markdown hard break when two lines within one paragraph should display on separate lines.

To send an existing release, open **Actions → Release / Send to Telegram → Run workflow** on `master`. Enter a tag such as `1.2.0` for one release, or leave it blank to send all published releases from oldest to newest. Each run sends the selected releases again. [Open the Telegram workflow](https://github.com/NBWSLeee/Server-Flying/actions/workflows/release-telegram.yml)

Both workflows use the repository secrets `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID`. Separate multiple channel IDs with commas, semicolons, or line breaks. The bot needs permission to post in each channel.

## License

Copyright 2026 MicroMoon (NBWSLeee)

See the [Apache License 2.0](LICENSE).
