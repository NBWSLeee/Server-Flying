# Server Flying — dev (based on 26.4)

This is the **development branch**, branched from `26.4`. It carries in-progress features that haven't yet been synced back to `26.4`/`26.4.1`, so it may be unstable or ahead of what's released — use the `26.4` branch instead if you just want a stable build. For commands, configuration, permissions, and the full list of supported versions, see the [main README](https://github.com/NBWSLeee/Server-Flying/blob/master/README.md) on `master`.

| Mod version | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- |
| `1.7.0+26.4` | 25+ | 0.20.1+ | 0.169.4+26.4 |

## Build from source

```sh
git clone --branch dev https://github.com/NBWSLeee/Server-Flying.git
cd Server-Flying
./gradlew build
```

The build runs the server regression tests and writes the mod JAR to `build/libs/`. Use the JAR without the `-sources` suffix. You can also run `./gradlew runClient` to test in a local world.
