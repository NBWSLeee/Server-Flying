# Server Flying

Server Flying adds `/fly` to Fabric servers. Players can toggle flight, adjust their speed, and control fall damage. Vanilla clients can join and use regular flight. Flying through blocks with `/fly phase` and stopping without drift with `/fly instantStop` require Server Flying on both the server and the player's client.

## Supported versions

| Minecraft | Mod version | Source branch | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- | --- | --- |
| 26.4 | `1.4.1+26.4` | [`26.4`](https://github.com/NBWSLeee/Server-Flying/tree/26.4) | 25+ | 0.20.1+ | 0.169.4+26.4 |

## Installation

1. Find your server's Minecraft version in the table and install the listed Java, Fabric Loader, and Fabric API versions.
2. Download the matching Server Flying JAR or build it from the matching source branch. [GitHub Releases](https://github.com/NBWSLeee/Server-Flying/releases) · [Build from source](#build-from-source)
3. Put the JAR in the server's `mods/` folder and restart the server.
4. Players who want to use `/fly phase` or `/fly instantStop` also need the matching Server Flying JAR and Fabric API in their Fabric client's `mods/` folder.

## Commands

Flight is available to everyone by default. Each player's toggle is independent.

| Command | Action | Access |
| --- | --- | --- |
| `/fly` | Toggle your flight | Players with flight permission |
| `/fly status` | Show your flight state, speeds, current dimension, settings, and permissions | Players with access to `/fly` |
| `/fly language [language]` | Show or set your message language. Use `default` to follow your Minecraft language | Players with access to `/fly` |
| `/fly language server [language]` | Show or set the console message language. Use `default` to restore English | Operators / console |
| `/fly <speed>` | Set a speed multiplier from `0.1` up to the server limit, where `1` is vanilla flight speed | Players with flight enabled and speed permission |
| `/fly maxSpeed [limit]` | Show or set the server speed limit from `0.1` to `100` | Operators / console |
| `/fly dimension <dimension> [true\|false]` | Show or set whether mod flight is allowed in that dimension | Operators / console |
| `/fly fallDamage [true\|false]` | Toggle or set your fall damage | Players with access to `/fly` |
| `/fly fallDamage default` | Follow the server's fall damage setting | Players with access to `/fly` |
| `/fly fallDamage global [true\|false]` | Toggle or set the server default | Operators / console |
| `/fly fallDamage global <true\|false> force` | Set the global value and lock it for all players | Operators / console |
| `/fly fallDamage global force <true\|false>` | Lock or unlock the current global value | Operators / console |
| `/fly phase [true\|false]` | Toggle or set whether you can fly through blocks | Players with access to `/fly` and phasing permission |
| `/fly phase default` | Follow the server's phasing setting | Players with access to `/fly` and phasing permission |
| `/fly phase global [true\|false]` | Toggle or set the server default for phasing | Operators / console |
| `/fly phase global <true\|false> force` | Set the global phasing value and lock it for all players | Operators / console |
| `/fly phase global force <true\|false>` | Lock or unlock the current global phasing value | Operators / console |
| `/fly instantStop [true\|false]` | Toggle or set instant stop for yourself | Players with access to `/fly` |
| `/fly instantStop default` | Follow the server's instant stop setting | Players with access to `/fly` |
| `/fly instantStop global [true\|false]` | Toggle or set the server default for instant stop | Operators / console |
| `/fly instantStop global <true\|false> force` | Set the global instant stop value and lock it for all players | Operators / console |
| `/fly instantStop global force <true\|false>` | Lock or unlock the current global instant stop value | Operators / console |
| `/fly safeExit [true\|false]` | Toggle or set safe phase exit for yourself | Players with access to `/fly` |
| `/fly safeExit default` | Follow the server's safe phase exit setting | Players with access to `/fly` |
| `/fly safeExit global [true\|false]` | Toggle or set the server default for safe phase exit | Operators / console |
| `/fly safeExit global <true\|false> force` | Set the global safe phase exit value and lock it | Operators / console |
| `/fly safeExit global force <true\|false>` | Lock or unlock the current global safe phase exit value | Operators / console |
| `/fly permissions <fly\|speed\|phase> operatorsOnly [true\|false]` | Show or set the operator-only rule for one feature | Operators / console |

If `/fly` was enabled when you logged out, flight resumes when you reconnect if you have permission and the current dimension allows it. Changing game modes preserves `/fly` and its speed while you have permission. Death preserves your `/fly` toggle and saved speed. After respawning, double-tap Jump to take off again in a dimension that allows flight.

The speed limit applies immediately to online players and also applies when restoring a saved speed. Raising the limit lets players use their saved speed again, up to the new limit. To disable mod flight in the Nether, run `/fly dimension minecraft:the_nether false`. Flight pauses when you enter a disabled dimension and resumes when you return to an allowed one. You can turn off paused flight with `/fly`.

Fall damage is disabled by default while Server Flying grants flight. When enabled, normal fall damage applies after you stop flying even while `/fly` is still enabled.

Phasing is off by default. When enabled, you can fly through blocks while actively flying with `/fly`. The first-person block overlay becomes translucent while phasing so you can see the scene behind it. Your game mode and its interaction permissions still apply. Block collision resumes when you stop flying.

Safe phase exit is on by default. If a player is inside a block when phasing ends, the server looks for a nearby clear landing spot and falls back to the world's spawn if needed. Turning safe exit off restores collision at the player's current position.

Instant stop is off by default. While flying with `/fly`, releasing the direction keys stops horizontal drift immediately. Releasing the ascend or descend key stops vertical drift independently.

Operators need permission level 2 or higher to run administrative commands. A global lock overrides personal settings and blocks personal changes for that setting. Unlocking restores previously saved personal overrides. `/fly status` shows whether each setting comes from a personal override, the global default, or a global lock.

## Languages

Server Flying supports English (`en_us`), Simplified Chinese (`zh_cn`), Traditional Chinese (`zh_tw`), Japanese (`ja_jp`), and Korean (`ko_kr`). For example, use `/fly language zh_cn` for your own messages or `/fly language server ja_jp` for the console.

The server sends translated Server Flying messages to each player, including players on vanilla clients. Players follow their Minecraft language by default and receive English when their language is unsupported. The console and RCON use a separate setting that defaults to English. Preferences take effect immediately and persist across restarts.

## Permissions

An operator or the console can query each feature's `operatorsOnly` setting by omitting the value, or change it by supplying `true` or `false`. For example, `/fly permissions phase operatorsOnly true` restricts phasing to operators by default. A compatible Fabric permissions provider can also grant or deny the following permissions by player or group.

| Feature | Permission node | Config key |
| --- | --- | --- |
| Flight | `serverflying:fly` | `permissions.fly.operatorsOnly` |
| Speed changes | `serverflying:speed` | `permissions.speed.operatorsOnly` |
| Phasing | `serverflying:phase` | `permissions.phase.operatorsOnly` |

All three `operatorsOnly` settings default to `false`. The flight operator restriction also applies to players with a permission provider grant. The speed and phasing operator settings supply defaults when the provider has no explicit rule. A global phasing lock still requires phasing permission.

## Server configuration

Flight access, speed limits, dimension restrictions, fall damage, phasing, instant stop, safe phase exit, and language preferences persist in `config/serverflying.properties`.

`maxSpeed` defaults to `100`. `disabledDimensions` is a comma-separated list of dimension IDs and defaults to empty. The `safeExit` key sets the global default, and `forceSafeExit` controls its lock. Their defaults are `true` and `false` respectively.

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
  -f source_branch=26.4 -f release_tag=v1.5.0 \
  -f 'release_title=Server Flying 1.5.0' -F release_notes=@./release-notes.md
```

The file keeps its Markdown line breaks. Use a blank line between paragraphs or a Markdown hard break when two lines within one paragraph should display on separate lines.

To send an existing release, open **Actions → Release / Send to Telegram → Run workflow** on `master`. Enter a tag such as `1.2.0` for one release, or leave it blank to send all published releases from oldest to newest. Each run sends the selected releases again. [Open the Telegram workflow](https://github.com/NBWSLeee/Server-Flying/actions/workflows/release-telegram.yml)

Both workflows use the repository secrets `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID`. Separate multiple channel IDs with commas, semicolons, or line breaks. The bot needs permission to post in each channel.

## License

Copyright 2026 MicroMoon (NBWSLeee)

See the [Apache License 2.0](LICENSE).
