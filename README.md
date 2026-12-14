# Server Flying

Fabric mod for **Minecraft 26.4**. Install on the server; vanilla clients supported.
Requires Java 25+, Fabric Loader 0.20.1+, and Fabric API 0.169.4+26.4.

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

Operators need permission level 2+. The settings persist in `config/serverflying.properties`.
Fall damage is disabled by default while Server Flying grants flight. When enabled, normal fall damage applies after you stop flying even while `/fly` is still enabled. While locked, everyone follows the global value and personal commands are blocked. Unlocking restores saved personal settings.

Build and run regression tests: `./gradlew build`.
Install `build/libs/server-flying-2.0.1+26.4.jar`.

Test in a local world: `./gradlew runClient`.

Forked from [Serverside-Fly-Mod](https://github.com/AeroAlpine/Serverside-Fly-Mod) by pingplus.
