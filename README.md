# Server Flying — Minecraft 26.4.1

This branch builds Server Flying for Minecraft **26.4.1**. For commands, configuration, permissions, and the full list of supported versions, see the [main README](https://github.com/NBWSLeee/Server-Flying/blob/master/README.md) on `master`.

| Mod version | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- |
| `1.7.0+26.4.1` | 25+ | 0.20.1+ | 0.169.4+26.4.1 |

## Build from source

```sh
git clone --branch 26.4.1 https://github.com/NBWSLeee/Server-Flying.git
cd Server-Flying
./gradlew build
```

The build runs the server regression tests and writes the mod JAR to `build/libs/`. Use the JAR without the `-sources` suffix. You can also run `./gradlew runClient` to test in a local world.
