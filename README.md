# Server Flying — Minecraft 26.4

This branch builds Server Flying for Minecraft **26.4**. For commands, configuration, permissions, and the full list of supported versions, see the [main README](https://github.com/NBWSLeee/Server-Flying/blob/master/README.md) on `master`.

| Mod version | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- |
| `1.7.0+26.4` | 25+ | 0.20.1+ | 0.169.4+26.4 |

## Build from source

```sh
git clone --branch 26.4 https://github.com/NBWSLeee/Server-Flying.git
cd Server-Flying
./gradlew build
```

The build runs the server regression tests and writes the mod JAR to `build/libs/`. Use the JAR without the `-sources` suffix. You can also run `./gradlew runClient` to test in a local world.

## New in this branch (not yet ported to `26.4.1`)

These commands are specific to `26.4` for now; the [main README](https://github.com/NBWSLeee/Server-Flying/blob/master/README.md) will document them once they are ported to `26.4.1` as well.

| Command | Action | Permission keys |
| --- | --- | --- |
| `/fly group create <name>` | Create an empty flight access group | `group` |
| `/fly group delete <name>` | Delete a group and clear it from the whitelist/blacklist if active | `group` |
| `/fly group add <name> <player>` | Add an online player to a group | `group` |
| `/fly group remove <name> <player>` | Remove an online player from a group | `group` |
| `/fly group list [name]` | List all groups and their member counts, or one group's members | `group` |
| `/fly group whitelist [name\|off]` | Show, set, or clear the group used as the flight whitelist | `group` |
| `/fly group blacklist [name\|off]` | Show, set, or clear the group used as the flight blacklist | `group` |
| `/fly verticalSpeed [multiplier\|default]` | Show or set the ascend/descend speed multiplier (`0.1`–`10`, default `1`), independent of `/fly speed` | `verticalSpeed` |
| `/fly reload` | Reload `config/serverflying.properties` from disk without restarting the server | `reload` |

`group`, `verticalSpeed`, and `reload` default to minimum OP level `2`, `2`, and `4` respectively. When a blacklist group is active, its members cannot use `/fly` regardless of their other permissions, and any of them already flying lose access immediately. When a whitelist group is active, only its members can use `/fly`; everyone else — including players who were already flying — loses access immediately. Deleting the active whitelist or blacklist group clears the restriction for everyone. Group membership is independent of OP level and Fabric permission nodes: it is checked in addition to them, not instead of them.

Every change to a global setting — max/vertical speed, dimension access, global flight options and their locks, permission levels, flight access groups, and config reloads — is appended to `config/serverflying-audit.log` with a timestamp, the responsible player (name and UUID) or console/RCON source, and a description of the change. The log is append-only and is not rotated by the mod.

A noclipping player no longer collides with other entities, matching the existing suppression of block collision: they cannot push mobs or players aside while phasing through them, and other entities cannot push them either. Turning noclip off restores normal pushing immediately.
