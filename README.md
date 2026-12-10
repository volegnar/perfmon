# Perfmon

A tiny process monitor for old Android phones. Written in plain Java 6 with no libraries and no permissions, and built to run on **Android 2.3.x** (Gingerbread).

![screenshot](https://github.com/volegnar/perfmon/blob/main/SC20261210-135412.png?raw=true)

## Features

- System CPU and RAM usage in the top bar
- Per-process CPU, memory (RSS) and importance, refreshed every 2 seconds
- Rows are sorted and colored by process importance
- Pause / Start button
- Tap a process, then press **Kill**, to `kill -9` it

## Colors

| Color | Importance |
|---|---|
| Green | foreground (app in use) |
| Yellow | perceptible (e.g. playing music) |
| Cyan | visible, but not in front |
| Magenta | running a background service |
| Dark gray | cached (killed first when RAM is low) |

## Root

Monitoring needs no root. Killing other apps does: the superuser request appears only after you press **Kill** in the dialog. Killing perfmon itself needs no root.

## Compile

I used AIDE version 3.2.200108 to compile the apk

## Compatibility

Developed and tested on Android 2.3.6. Android 5.1 and later only report your own app's processes, and Android 8 and later also block access to `/proc`, so the app is meant for older devices.

## Additional
- Icon made with ChatGPT, idea by me
- Code and README improved by Claude
