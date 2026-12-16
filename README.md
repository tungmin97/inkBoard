# InkBoard

[![Android Release](https://github.com/tungmin97/inkBoard/actions/workflows/android-release.yml/badge.svg)](https://github.com/tungmin97/inkBoard/actions/workflows/android-release.yml)
[![GitHub Release](https://img.shields.io/github/v/release/tungmin97/inkBoard)](https://github.com/tungmin97/inkBoard/releases)

**A HOME launcher for Android e-ink tablets.**

Most launchers are designed for LCD and OLED screens. Scrolling, animation and gray shadows look sluggish and leave ghosting on e-paper. InkBoard uses black and white, minimal animation, large touch targets and manual paging. Pin your favorite apps to Home and open them with one tap.

| | |
|--|--|
| **Compatibility** | Android e-ink tablets that support APK installation and third-party launchers, including BOOX, Hisense, iReader and educational tablets |
| **Package** | `ai.openduo.inkboard` |
| **Download** | Signed APK from [GitHub Releases](https://github.com/tungmin97/inkBoard/releases) |

> The **iReader Ocean 4 Turbo** is the primary development target. See the [device log](docs/OCEAN_4_TURBO.md) for pending hardware checks. Screenshots below show an earlier build.

![InkBoard home screen](docs/images/01-home.png)

---

## Why build this?

E-paper suits long reading sessions. Phone-style home screens introduce some familiar problems.

- Stock launchers show too much information, use lots of animation and sometimes flash the whole screen on a single tap.
- General-purpose launchers stack cards and translucent layers that leave noticeable ghosting.
- Often all you need is the time, a line of text, a few favorite apps and an occasional file transfer.

InkBoard focuses on those tasks with high-contrast black and white, ripple-free taps and manual paging without inertial scrolling.

---

## Features (all devices)

| Feature | Description |
|------|------|
| Home | Motto, large clock and date, memory, CPU and battery percentage, shortcut grid (**4 / 8 / 12 / 16 / 24**, default 8). InkBoard hides the top status bar while visible. |
| APPS | Launch apps from a 4 × 5 grid with manual paging. Long-press an app to hide it or request uninstall for a user-installed app. Android asks for confirmation. |
| MENU | Rotation, motto, shortcut slots, home density and system settings. **Hidden apps** appears when needed. Tap an app there to restore it and any pins you haven't replaced. |
| SENDER | Upload files or folders from a browser on the same network. Going back stops the temporary server. |
| Built-in tools | Clear background apps and lock the screen. Both actions can be pinned to Home. |

![APPS](docs/images/02-apps.png)
![MENU](docs/images/03-menu.png)
![SENDER](docs/images/05-sender.png)

Once InkBoard is the default home app, press Home to return to it. The reader manages display refresh.

---

## Installation

1. Download the latest APK from [Releases](https://github.com/tungmin97/inkBoard/releases).
2. Enable USB debugging and install [platform-tools](https://developer.android.com/tools/releases/platform-tools) on your computer.
3. Run the following commands.

```bash
adb install -r InkBoard-vX.Y.Z.apk
adb shell appops set ai.openduo.inkboard WRITE_SETTINGS allow   # Required for rotation
adb shell am start -n ai.openduo.inkboard/.MainActivity
```

4. System settings → Default apps → Home app → **InkBoard**

**Enable the lock screen shortcut.** Locking requires separate device administrator access for InkBoard in addition to any `WRITE_SETTINGS` permission. Approve the system prompt the first time you tap Lock screen. If the prompt does not appear, run the following command.

```bash
adb shell dpm set-active-admin --user current \
  ai.openduo.inkboard/.admin.InkBoardDeviceAdminReceiver
```

You can also enable it under Settings → Security (or Security & privacy) → Device admin apps → InkBoard.

**Enable ADB**
- On most devices, go to Settings → About device → tap Build number repeatedly → Developer options → USB debugging.

---

## Installation (for AI agents)

Copy the entire block below to the agent. **Do not build locally.** Use a release APK and adb.

```text
Install InkBoard (package ai.openduo.inkboard) and complete initial setup.

Guidelines
- Use a GitHub release APK supplied by the user or download the latest release APK. Run ./gradlew only if requested.
- Run adb devices first. If no device appears, guide the user through enabling ADB.

A. Enable USB debugging
On most devices, open Settings → About device → tap Build number seven times → Developer options → USB debugging → Allow this computer.
Run adb devices again. The status must be device. If it says unauthorized, ask the user to tap Allow.

B. Install
adb install -r <APK>
adb shell appops set ai.openduo.inkboard WRITE_SETTINGS allow
adb shell am start -n ai.openduo.inkboard/.MainActivity
Tell the user to select Settings → Default apps → Home app → InkBoard.

Report the device model, adb devices status, installation result and WRITE_SETTINGS status.
```

---

## Releases

Pushing a `v*` tag triggers a signed build and creates a [GitHub Release](https://github.com/tungmin97/inkBoard/releases). The tag must match `v` plus `versionName` in `app/build.gradle.kts`, for example `v1.0.5`. Pushing to `main` does not publish a release.

```bash
git tag v1.0.5 && git push origin v1.0.5
```

The `ANDROID_KEYSTORE_*` secrets follow the same certificate naming convention as [InkFlow](https://github.com/kuaner/inkflow).

---

## Documentation

| Document | Contents |
|------|------|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules and state flow |
| [docs/INKBOARD_UI.md](docs/INKBOARD_UI.md) | Monochrome UI and e-ink interaction |
| [docs/OCEAN_4_TURBO.md](docs/OCEAN_4_TURBO.md) | iReader Ocean 4 Turbo development and hardware checks |
| [AGENTS.md](AGENTS.md) | Engineering guidelines for contributors and agents |

Screenshots live in `docs/images/`.
