# ReSneak

A small client-side Fabric mod that stops your own sneak, sprint and spyglass from flickering on a laggy server.

## What it fixes

A server sends your own actions back to you. With lag, that echo arrives after you have already moved on, and it briefly puts the old state back:

- [MC-159163](https://bugs.mojang.com/browse/MC-159163): tapping sneak dips the camera twice.
- [MC-248973](https://bugs.mojang.com/browse/MC-248973): tapping sprint or swim, or quickly using a spyglass, flickers.

ReSneak only changes how your client handles what the server sends. It sends nothing extra to the server.

If you stop sprinting and start again at once, the FOV can still dip once: ReSneak never gives back a speed boost the server just removed, because that would make you faster than the server allows.

## Supported versions

Minecraft 1.21.11, 26.3, 26.4 and 26.4.1 with Fabric Loader. Fabric API is not needed.

It can't be installed together with SneakFix.

## Config

`config/resneak.json` is created on the first start. Changes apply after a restart.

| Option | Default | What it does |
| --- | --- | --- |
| `fixPose` | `true` | Ignores late echoes of your own pose (sneaking). |
| `fixSprint` | `true` | Holds back late echoes of your own sprint and swim state. |
| `fixItemUse` | `true` | Holds back late echoes of your own item use (spyglass and others). |

If the file can't be read, or a value isn't `true` or `false`, the default is used, a warning is logged and your file is left as it is.

## Building

```sh
./gradlew buildAndCollect
```

The jars for all versions end up in `build/libs/`.

## Testing

```sh
./gradlew test
```

The lag test starts a real client and a dedicated server, delays every packet by 3 ticks (150 ms) each way and counts what the player sees. Running it accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA) in the test's own run directory. Run one version at a time:

```sh
# Shows the vanilla bugs with the fixes off; logs the counts with them on
./gradlew :26.4.1:runClientGameTest

# Also fails unless each case happens exactly once with the fixes on
./gradlew :26.4.1:runClientGameTest -PassertFix=true
```

Look for the `RESULT` lines in the output. On a Linux machine without a screen:

```sh
SDL_VIDEO_FORCE_EGL=1 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew :26.4.1:runClientGameTest
```

The test lives in `src/gametest` as a separate test mod and is not part of the released jar.

## Credits

The idea comes from SneakFix by Lightningbulb and Sneak Tweak by Lortseam. No code was copied from either.
