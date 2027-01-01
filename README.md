<p align="center">
  <img src="./assets/server-flying.png" alt="Server Flying icon" width="160">
</p>

<h1 align="center">Server Flying</h1>

<p align="center">Minecraft fabric mod to support /fly on a fabric server.</p>

Server Flying adds `/fly` to Fabric servers. Players can toggle flight, adjust their speed, and control fall damage. Vanilla clients can join and use regular flight. Noclip, Translucent View, and instant stop require Server Flying on both the server and the player's client.

Also available on [CurseForge](https://www.curseforge.com/minecraft/mc-mods/server-flying).

## Supported versions

| Minecraft | Mod version | Source branch | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- | --- | --- |
| 26.4 | `1.7.1+26.4` | [`26.4`](https://github.com/NBWSLeee/Server-Flying/tree/26.4) | 25+ | 0.20.1+ | 0.169.4+26.4 |
| 26.4.1 | `1.7.1+26.4.1` | [`26.4.1`](https://github.com/NBWSLeee/Server-Flying/tree/26.4.1) | 25+ | 0.20.1+ | 0.169.4+26.4.1 |

## Installation

1. Find your server's Minecraft version in the table and install the listed Java, Fabric Loader, and Fabric API versions.
2. Download the matching Server Flying JAR, or build it from the matching source branch — see that branch's README for build instructions. [GitHub Releases](https://github.com/NBWSLeee/Server-Flying/releases)
3. Put the JAR in the server's `mods/` folder and restart the server.
4. Players who want to use `/fly noclip`, `/fly translucentView`, or `/fly instantStop` also need the matching Server Flying JAR and Fabric API in their Fabric client's `mods/` folder.

## Commands

Flight is available to everyone by default. Personal commands require `fly` access as well as the listed feature permission. Run `/fly` to toggle flight. To check a setting without changing it, omit its value. See [Permissions](#permissions) for the default OP levels and how to change them.

| Command | Action | Permission keys |
| --- | --- | --- |
| `/fly [true\|false]` | Toggle your flight or set it explicitly | `fly` |
| `/fly status` | Show your flight state, speeds, current dimension, settings, and permissions | `status` |
| `/fly language [language]` | Show or set your message language. Use `default` to follow your Minecraft language | `language` |
| `/fly language server [language]` | Show or set the console message language. Use `default` to restore English | `serverLanguage` |
| `/fly speed [multiplier]` | Show your speed and limits, or set a multiplier from `0.1` up to your effective limit while flight is enabled. `1` is vanilla flight speed | `speed` |
| `/fly speed preset list` | List your saved speed presets | `speed`, `preset` |
| `/fly speed preset save <name> <speed>` | Save or replace one of your flight speed presets | `speed`, `preset` |
| `/fly speed preset use <name>` | Switch to a saved speed while your flight is enabled | `speed`, `preset` |
| `/fly speed preset remove <name>` | Delete one of your saved speed presets | `speed`, `preset` |
| `/fly maxSpeed [limit\|default]` | Show or set the server speed limit from `0.1` to `100`, or reset it to `100` | `maxSpeed` |
| `/fly maxSpeed dimension <dimension> [limit\|default]` | Show, set, or reset a dimension's flight speed limit | `dimensionSpeed` |
| `/fly dimension <dimension> [true\|false]` | Show or set whether mod flight is allowed in that dimension | `dimension` |
| `/fly player <player> [true\|false]` | Inspect or set Server Flying for an online player | `player` |
| `/fly player <player> grant` | Show an online player's current temporary grant | `grant` |
| `/fly player <player> grant <duration> [slowFall]` | Give or renew temporary flight access for an online player | `grant` |
| `/fly player <player> grant revoke` | Revoke an online player's temporary grant | `grant` |
| `/fly actionBar [true\|false]` | Show or set your flight display above the hotbar | `actionBar` |
| `/fly fallDamage [true\|false]` | Show or set your fall damage | `fallDamage` |
| `/fly fallDamage default` | Follow the server's fall damage setting | `fallDamage` |
| `/fly fallDamage global [true\|false]` | Show or set the server default | `fallDamageGlobal` |
| `/fly fallDamage global <true\|false> force` | Set the global value and lock it for all players | `fallDamageGlobal`, `fallDamageForce` |
| `/fly fallDamage global force <true\|false>` | Lock or unlock the current global value | `fallDamageForce` |
| `/fly noclip [true\|false]` | Show or set whether you can fly through blocks | `noclip` |
| `/fly noclip default` | Follow the server's noclip setting | `noclip` |
| `/fly noclip global [true\|false]` | Show or set the server default for noclip | `noclipGlobal` |
| `/fly noclip global <true\|false> force` | Set the global noclip value and lock it for all players | `noclipGlobal`, `noclipForce` |
| `/fly noclip global force <true\|false>` | Lock or unlock the current global noclip value | `noclipForce` |
| `/fly translucentView [true\|false]` | Show or set translucent terrain during your flight | `translucentView` |
| `/fly translucentView default` | Follow the server's Translucent View setting | `translucentView` |
| `/fly translucentView global [true\|false]` | Show or set the server default for Translucent View | `translucentViewGlobal` |
| `/fly translucentView global <true\|false> force` | Set the global value and lock it for all players | `translucentViewGlobal`, `translucentViewForce` |
| `/fly translucentView global force <true\|false>` | Lock or unlock the current global Translucent View value | `translucentViewForce` |
| `/fly instantStop [true\|false]` | Show or set instant stop for yourself | `instantStop` |
| `/fly instantStop default` | Follow the server's instant stop setting | `instantStop` |
| `/fly instantStop global [true\|false]` | Show or set the server default for instant stop | `instantStopGlobal` |
| `/fly instantStop global <true\|false> force` | Set the global instant stop value and lock it for all players | `instantStopGlobal`, `instantStopForce` |
| `/fly instantStop global force <true\|false>` | Lock or unlock the current global instant stop value | `instantStopForce` |
| `/fly safeExit [true\|false]` | Show or set safe noclip exit for yourself | `safeExit` |
| `/fly safeExit default` | Follow the server's safe noclip exit setting | `safeExit` |
| `/fly safeExit global [true\|false]` | Show or set the server default for safe noclip exit | `safeExitGlobal` |
| `/fly safeExit global <true\|false> force` | Set the global safe noclip exit value and lock it | `safeExitGlobal`, `safeExitForce` |
| `/fly safeExit global force <true\|false>` | Lock or unlock the current global safe noclip exit value | `safeExitForce` |
| `/fly group create <name>` | Create an empty flight access group | `group` |
| `/fly group delete <name>` | Delete a group and clear it from the whitelist/blacklist if active | `group` |
| `/fly group add <name> <player>` | Add an online player to a group | `group` |
| `/fly group remove <name> <player>` | Remove an online player from a group | `group` |
| `/fly group list [name]` | List all groups and their member counts, or one group's members | `group` |
| `/fly group whitelist [name\|off]` | Show, set, or clear the group used as the flight whitelist | `group` |
| `/fly group blacklist [name\|off]` | Show, set, or clear the group used as the flight blacklist | `group` |
| `/fly verticalSpeed [multiplier\|default]` | Show or set the ascend/descend speed multiplier (`0.1`–`10`, default `1`), independent of `/fly speed` | `verticalSpeed` |
| `/fly reload` | Reload `config/serverflying.properties` from disk without restarting the server | `reload` |
| `/fly permissions list [feature]` | Show the minimum OP level for one feature or list all levels | `list` |
| `/fly permissions set <feature> <level>` | Set a feature's minimum OP level from `0` to `4` | `manage` |

If `/fly` was enabled when you logged out, flight resumes when you reconnect if you have permission and the current dimension allows it. Changing game modes preserves `/fly` and its speed while you have permission. Death preserves your `/fly` toggle and saved speed. After respawning, double-tap Jump to take off again in a dimension that allows flight.

The speed limit applies immediately to online players and also applies when restoring a saved speed. Raising the limit lets players use their saved speed again, up to the new limit. To disable mod flight in the Nether, run `/fly dimension minecraft:the_nether false`. Flight pauses when you enter a disabled dimension and resumes when you return to an allowed one. You can turn off paused flight with `/fly`.

Use `/fly player Alex true` to let Alex take off by double-tapping Jump. Alex needs regular or temporary access to `/fly`, and the current dimension must allow flight. Use `false` to turn off mod flight or run `/fly player Alex` to inspect Alex's settings. Creative and spectator retain their built-in flight.

Use `/fly player Alex grant 10m` to give Alex ten minutes of temporary flight access. Alex can run `/fly` to take off. Durations use `s`, `m`, `h`, or `d`, with a maximum of 30 days. The timer keeps running while the player is offline or the server is stopped. The player receives warnings at around one minute and ten seconds remaining. Add `slowFall` to apply 30 seconds of Slow Falling if the grant ends and the player loses flight while airborne. Grants temporarily meet the `fly` OP requirement. A Fabric permission provider's explicit denial and all other feature and dimension rules still apply.

Use `/fly maxSpeed dimension minecraft:the_nether 2` to cap the Nether at twice vanilla flight speed. The lower of the server and dimension limits applies. Run `/fly maxSpeed dimension minecraft:the_nether` to see the configured and effective limits, or add `default` to restore the server limit. Returning to a dimension with a higher limit restores the saved speed up to that limit. The server and dimension limits use the `maxSpeed` and `dimensionSpeed` permissions respectively.

Save a speed with `/fly speed preset save building 0.5`, then switch to it with `/fly speed preset use building`. Each player can save up to 16 presets. Names can contain 1 to 24 ASCII letters, digits, underscores, or hyphens. Using a preset applies the current speed limit while preserving the saved multiplier.

Enable `/fly actionBar true` to see your flight state, current speed, and any remaining temporary flight time above the hotbar. If a dimension blocks your flight, the display shows the reason. This setting is off by default and works on vanilla clients.

Fall damage is disabled by default while Server Flying grants flight. When enabled, normal fall damage applies after you stop flying even while `/fly` is still enabled.

Noclip is off by default. When enabled, you can fly through blocks while actively flying with `/fly`. When the camera enters a block during noclip, the client draws visible terrain at 25% opacity and hides the first-person block overlay. Your game mode and its interaction permissions still apply. Block collision resumes when you stop flying. Noclipping players also stop colliding with other entities: they cannot push mobs or players aside while phasing through them, and other entities cannot push them either. Normal pushing resumes immediately once noclip ends.

Translucent View is off by default. Use `/fly translucentView true` while flying to draw visible terrain at 25% opacity, even in open air. This setting works independently of noclip. With Translucent View off, terrain becomes translucent only when the camera enters a block during noclip. The client keeps drawing each chunk until its replacement is ready, so switching views does not blank the terrain.

Safe noclip exit is on by default. If a player is inside a block when noclip ends, the server looks for a nearby clear landing spot and falls back to the world's spawn if needed. Turning safe exit off restores collision at the player's current position.

Instant stop is off by default. While flying with `/fly`, releasing the direction keys stops horizontal drift immediately. Releasing the ascend or descend key stops vertical drift independently.

A global lock overrides personal settings and blocks personal changes for that setting. Unlocking restores previously saved personal overrides. `/fly status` shows whether each setting comes from a personal override, the global default, or a global lock.

Changes to global settings for fall damage, noclip, Translucent View, instant stop, and safe noclip exit announce the result in chat to all online players. This includes setting the default, locking it, and unlocking it. Each player sees the message in their chosen language. The server console also shows the result, and RCON receives a reply when it runs the command. Personal changes send feedback to the player who made them.

Flight access groups restrict who can use `/fly` as a whitelist or a blacklist. Create a group with `/fly group create trusted`, add or remove online players with `/fly group add trusted Alex` / `/fly group remove trusted Alex`, and see its members with `/fly group list trusted` (or `/fly group list` for every group). Activate a group with `/fly group whitelist trusted` or `/fly group blacklist trusted`, and clear it with `off`. A blacklist blocks its members from using `/fly` regardless of their other permissions; a whitelist restricts `/fly` to only its members. Activating, deactivating, or editing a group applies immediately to anyone already flying, not just to future uses of `/fly`. Deleting the active whitelist or blacklist group clears the restriction for everyone. Group membership is checked in addition to OP level and Fabric permission nodes, not instead of them.

`/fly verticalSpeed` scales ascend and descend speed independently of `/fly speed`, from `0.1` to `10` with a default of `1`. Run `/fly verticalSpeed` alone to see the current value, or `/fly verticalSpeed default` to reset it.

`/fly reload` re-reads `config/serverflying.properties` from disk and applies the changes — including to online players' flight state — without restarting the server. If the file fails to parse, the previous configuration stays in effect and the command reports the failure.

Every change to a global setting — speed limits, dimension access, global flight options and their locks, permission levels, flight access groups, and config reloads — is appended to `config/serverflying-audit.log` with a timestamp, the responsible player (name and UUID) or console/RCON source, and a description of the change. The log is append-only and is not rotated by the mod.

## Languages

Server Flying bundles localized command feedback, status, errors, and global announcements for English (`en_us`), Chinese (`zh_cn`), and Japanese (`ja_jp`). The server sends the translated messages to each player, including players on vanilla clients. Any other client or console language falls back to English.

The permission list, edit confirmations, and permission errors from Server Flying use the recipient's selected language, including the feature name itself (for example, `translucentView` is shown as "Translucent View" to an English speaker). Use the feature's command key, not its localized name, when running `/fly permissions set`.

| Audience | Set a language | Restore the default |
| --- | --- | --- |
| Your messages | `/fly language zh_cn` | `/fly language default` follows your Minecraft language and falls back to English if the code is unsupported. |
| Console and RCON | `/fly language server ja_jp` | `/fly language server default` restores English. |

Press Tab after `/fly language ` or `/fly language server ` to see the available codes (`en_us`, `zh_cn`, `ja_jp`). Running either command without a language shows the current language. Settings take effect immediately and persist across restarts.

## Permissions

Use `/fly permissions list` to see current minimum OP levels, or add a feature key such as `noclip` to check one level. Level `0` allows ordinary players. Levels `1` through `4` require the corresponding Minecraft OP level or higher. A Fabric permission provider can deny access per player or group. A grant from the provider still requires the configured minimum OP level.

| Feature keys | Default minimum OP level |
| --- | --- |
| `fly`, `speed`, `status`, `language`, `preset`, `actionBar` | 0 |
| `fallDamage`, `noclip`, `translucentView`, `instantStop`, `safeExit` | 0 |
| `maxSpeed`, `dimension`, `dimensionSpeed`, `player`, `grant`, `serverLanguage`, `list`, `manage`, `group`, `verticalSpeed` | 2 |
| `fallDamageGlobal`, `noclipGlobal`, `translucentViewGlobal`, `instantStopGlobal`, `safeExitGlobal` | 2 |
| `fallDamageForce`, `noclipForce`, `translucentViewForce`, `instantStopForce`, `safeExitForce` | 2 |
| `reload` | 4 |

Viewing the list and editing permissions both default to OP level 2. Configure them separately with `list` and `manage`. For example, `/fly permissions set list 1` lets players with OP level 1 or higher view the list. `/fly permissions set manage 3` requires OP level 3 or higher for future edits, including changes to `manage` itself. Changes take effect immediately and are saved as `permissions.<feature>.level` in `config/serverflying.properties`.

Global settings and permission management can be accessed independently of personal flight. Changing an unlocked global value requires the feature's `Global` permission. Changing the lock alone requires its `Force` permission. Changing a locked value or setting and locking a value in the same command requires both permissions.

Server Flying checks Fabric nodes named `serverflying:<feature>` using the lowercase form of the key. For example, `translucentView` uses `serverflying:translucentview`. A global lock still respects each player’s access to flight features. Players below the personal `fallDamage` or `safeExit` level follow the server setting for that option.

## Server configuration

Permission levels, speed limits, dimension restrictions, fall damage, noclip, Translucent View, instant stop, safe noclip exit, language preferences, temporary grants, speed presets, and action bar settings persist in `config/serverflying.properties`.

`maxSpeed` defaults to `100`. Optional dimension limits are saved as `dimensionMaxSpeed.<dimension>`. `disabledDimensions` is a comma-separated list of dimension IDs and defaults to empty. `fallDamage` sets the global default for fall damage while Server Flying grants flight, and `forceFallDamage` locks that value for all players with the fall damage permission. Both default to `false`. `noclip` sets the global default for flying through blocks, and `forceNoclip` locks that value for all players with noclip permission. Both default to `false`. `safeExit` defaults to `true`, and its global lock `forceSafeExit` defaults to `false`.

`translucentView` sets the global default for Translucent View, and `forceTranslucentView` locks that value. Both default to `false`. `instantStop` sets the global default for instant stop, and `forceInstantStop` locks that value. Both default to `false`.

The server automatically adjusts the movement limit for active `/fly` flight based on the approved speed and continues to check movement against that limit.

## Publishing releases

1. Push the source changes and updated `mod_version` to the Minecraft version branch.
2. Open **Actions → Release / Publish → Run workflow**, select `master` as the workflow branch, and set `source_branch` to the Minecraft version branch. Use `release_tag` for a custom tag and `release_title` for a custom display title. Their defaults are the part of `mod_version` before `+` and `Server Flying` followed by the full `mod_version`, respectively. [Open the publish workflow](https://github.com/NBWSLeee/Server-Flying/actions/workflows/release-publish.yml)
3. In the web form, enter notes in `release_notes`. For multiline Markdown, start with `escaped:` and write `\n` for a line break or `\n\n` for a blank line. For example, paste `escaped:## Changes\n\n- First change\n- Second change` into the field. To include a literal `\n` in this format, type `\\n`. You can also set `release_notes_file` to the path of a Markdown file on the selected source branch, such as `CHANGELOG.md`. Leave both fields blank to generate notes automatically.
4. GitHub Actions builds and tests the JAR from the selected branch. It creates the tag at the tested commit or verifies that an existing tag points to it. It then publishes the JAR under **Assets** and sends the release to Telegram. [View published releases](https://github.com/NBWSLeee/Server-Flying/releases)

To publish notes from a local Markdown file without adding it to the repository, run the workflow with GitHub CLI. Replace the example tag and title with the ones you want to publish.

```sh
gh workflow run release-publish.yml --repo NBWSLeee/Server-Flying --ref master \
  -f source_branch=26.4 -f release_tag=v1.6.1 \
  -f 'release_title=Server Flying 1.6.1' -F release_notes=@./release-notes.md
```

The file keeps its Markdown line breaks. Use a blank line between paragraphs or a Markdown hard break when two lines within one paragraph should display on separate lines.

To send an existing release, open **Actions → Release / Send to Telegram → Run workflow** on `master`. Enter a tag such as `1.2.0` for one release, or leave it blank to send all published releases from oldest to newest. Each run sends the selected releases again. [Open the Telegram workflow](https://github.com/NBWSLeee/Server-Flying/actions/workflows/release-telegram.yml)

Both workflows use the repository secrets `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID`. Separate multiple channel IDs with commas, semicolons, or line breaks. The bot needs permission to post in each channel.

## Acknowledgements

Server Flying was inspired by aeroalpine's [Serverside Fly Mod](https://github.com/AeroAlpine/Serverside-Fly-Mod).

## License

Copyright 2026 MicroMoon (NBWSLeee)

See the [Apache License 2.0](LICENSE).
