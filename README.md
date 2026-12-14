# Server Flying

Server Flying is a server-side Fabric mod that adds `/fly` to Minecraft. Players can toggle flight, adjust their flight speed, and control fall damage. Vanilla clients can join without installing the mod.

## Supported versions

| Minecraft | Mod version | Source branch | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- | --- | --- |
| 26.4 | `1.0.0+26.4` | [`26.4`](https://github.com/NBWSLeee/Server-Flying/tree/26.4) | 25+ | 0.20.1+ | 0.169.4+26.4 |

## Installation

1. Find your server's Minecraft version in the table and install the listed Java, Fabric Loader, and Fabric API versions.
2. Download the matching Server Flying JAR from [GitHub Releases](https://github.com/NBWSLeee/Server-Flying/releases) when available. You can also [build the JAR from the matching source branch](#build-from-source).
3. Put the JAR in the server's `mods/` folder and restart the server.

## Commands

Flight is available to everyone by default. Each player's toggle is independent.

| Command | Action | Access |
| --- | --- | --- |
| `/fly` | Toggle your flight | Players |
| `/fly <speed>` | Set speed from 0.1–100; `1` = normal | Players with flight enabled |
| `/fly fallDamage [true\|false]` | Toggle or set your fall damage | Players with access to `/fly` |
| `/fly fallDamage default` | Follow the server's fall damage setting | Players with access to `/fly` |
| `/fly fallDamage global [true\|false]` | Toggle or set the server default | Operators / console |
| `/fly fallDamage global <true\|false> force` | Set the global value and lock it for all players | Operators / console |
| `/fly fallDamage global force <true\|false>` | Lock or unlock the current global value | Operators / console |
| `/fly operatorsOnly` | Show the access setting | Operators / console |
| `/fly operatorsOnly true` | Restrict flight to operators | Operators / console |
| `/fly operatorsOnly false` | Allow everyone to fly | Operators / console |

If `/fly` was enabled when you logged out, flight resumes at your saved speed when you reconnect, provided you still have permission to use it. Changing game modes preserves `/fly` and its speed while you have permission. Respawning after death clears the mod's flight state and saved speed.

Operators need permission level 2+. The settings persist in `config/serverflying.properties`.
Fall damage is disabled by default while Server Flying grants flight. When enabled, normal fall damage applies after you stop flying even while `/fly` is still enabled. While locked, everyone follows the global value and personal commands are blocked. Unlocking restores saved personal settings.

## Build from source

Check out the branch for the Minecraft version you want to build. For example, use these commands for Minecraft 26.4.

```sh
git clone --branch 26.4 https://github.com/NBWSLeee/Server-Flying.git
cd Server-Flying
./gradlew build
```

The build runs the server regression tests and writes the mod JAR to `build/libs/`. Use the JAR without the `-sources` suffix. You can also run `./gradlew runClient` to test in a local world.
