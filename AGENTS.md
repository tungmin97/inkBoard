# InkBoard project collaboration guide

This file at the project root guides agents and contributors. Read it before editing code and preserve existing changes in the workspace.

For more detail on architecture and device behavior, see the following documents.

| Document | Contents |
|------|------|
| [README.md](README.md) | Product overview and **complete installation instructions for agents** |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Module boundaries, state flow and adding features |
| [docs/INKBOARD_UI.md](docs/INKBOARD_UI.md) | Monochrome UI and e-ink interaction conventions |

---

## Project overview

InkBoard is a **HOME launcher** (default home screen) for **Android e-ink tablets**.

- Official package name is `ai.openduo.inkboard`.
- Repository https://github.com/tungmin97/inkBoard
- Primary development and validation target is the **iReader Ocean 4 Turbo**.
- Other e-ink devices can also use InkBoard as a standard launcher.

The home screen has an editable motto on the left, a large clock, date and memory load on the right, and **eight pinned shortcuts** below by default. Black and white, minimal animation, large touch targets and manual paging reduce ghosting and unnecessary full refreshes.

---

## Package and version

| Item | Value |
|----|-----|
| `applicationId` / `namespace` | `ai.openduo.inkboard` |
| Version fields | `versionCode` and `versionName` in `app/build.gradle.kts` |
| Former package (retired) | `com.kuaner.inkboard` — uninstall the old package when upgrading. Deactivate device administrator access first if enabled. |
| Launch activity | `ai.openduo.inkboard/.MainActivity` |

Kotlin source root

```text
app/src/main/java/ai/openduo/inkboard/
```

---

## Common build and installation commands

Run these commands from the project root.

```bash
# Debug build for routine UI and feature changes using the shell’s Android and Java environment
./gradlew --no-daemon :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Launch
adb shell am start -n ai.openduo.inkboard/.MainActivity
```

**Do not build locally by default** for device installation. Use a **signed APK from GitHub Releases**. Run `./gradlew` only when the user explicitly requests code changes or debugging.

Recommended checks after installation

```bash
adb shell appops set ai.openduo.inkboard WRITE_SETTINGS allow
adb shell am start -n ai.openduo.inkboard/.MainActivity
```

If a command cannot set the default home app, direct the user to System settings → Default apps → Home app → InkBoard.

---

## Release signing and publishing

Follow InkFlow’s release process.

### Certificate (local only, never commit)

| Item | Value |
|----|-----|
| Keystore file | `~/Library/Application Support/InkFlow/release.jks` (OpenDuo release certificate **shared with InkFlow** upstream) |
| Keychain service | `InkFlow Android Release` |
| Keychain accounts | `keystore-password`, `key-password` |
| key alias | `inkflow` |

Example password lookups (**never print passwords in logs or chat**)

```bash
security find-generic-password -s 'InkFlow Android Release' -a 'keystore-password' -w
security find-generic-password -s 'InkFlow Android Release' -a 'key-password' -w
```

### Environment variables for local signed builds

`app/build.gradle.kts` enables release signing only when `INKBOARD_KEYSTORE_PATH` is set.

```bash
export INKBOARD_KEYSTORE_PATH="$HOME/Library/Application Support/InkFlow/release.jks"
export INKBOARD_KEYSTORE_PASSWORD="$(security find-generic-password -s 'InkFlow Android Release' -a 'keystore-password' -w)"
export INKBOARD_KEY_ALIAS=inkflow
export INKBOARD_KEY_PASSWORD="$(security find-generic-password -s 'InkFlow Android Release' -a 'key-password' -w)"
./gradlew --no-daemon :app:assembleRelease
# Output at app/build/outputs/apk/release/app-release.apk
```

### GitHub Actions

Workflow [android-release.yml](.github/workflows/android-release.yml)

| Trigger | Behavior |
|------|------|
| Push a `v*` tag | Sign the build, upload the artifact and **create a GitHub Release** with an APK named `InkBoard-vX.Y.Z.apk` |
| `workflow_dispatch` | Sign the build and upload the artifact without publishing a release |
| Push to `main` | Does **not** trigger a release build |

The tag must equal `v` plus `versionName` in `app/build.gradle.kts` (for example, version `1.0.0` → tag `v1.0.0`).

Repository secrets (configured upstream under the same names as InkFlow)

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Release example

```bash
# First update versionName and versionCode in app/build.gradle.kts and commit the changes
git tag v1.0.1
git push origin v1.0.1
```

---

## Code structure (quick reference)

```text
ai.openduo.inkboard
├── MainActivity.kt              Entry point and Compose setup
├── InkBoardApp.kt               Application startup and cold-start bootstrap
├── LauncherViewModel.kt         Single state coordinator
├── LauncherUiState.kt           Read-only UI state
├── data/
│   ├── AppRepository.kt         App discovery and launching
│   ├── PreferencesRepository.kt DataStore for shortcuts and motto
│   ├── KoboyoIconRepository.kt  Offline icon catalog and bundled SVG assets
│   ├── MonoIconCache.kt         Monochrome icon cache
│   └── HomeOrnaments.kt         Decorative animals on Home (assets)
├── ui/
│   ├── LauncherActions.kt       User actions from screens to the ViewModel
│   ├── home/                    Home, routing and motto editing
│   ├── apps/                    Eight slots by default and app list
│   ├── icons/                   Koboyo icon picker
│   ├── controls/                MENU controls for rotation and system settings
│   ├── sender/                  Local network file transfer UI
│   ├── components/              Paper frame, pagination and ripple-free taps
│   └── theme/                   InkPaper, InkBlack and other theme values
├── util/
│   ├── SystemControls.kt        Rotation, screen locking and background app cleanup
│   ├── SenderServer.kt          Temporary HTTP upload server
│   └── SystemMetrics.kt         Memory and load
└── admin/                       Device administrator for screen locking. Deactivate before uninstalling.
```

Dependency direction (keep it one-way)

- Screens have **read-only** access to `LauncherUiState` and send user actions through `LauncherActions`.
- Screens **never** access DataStore or PackageManager directly.
- Shared components do not depend on feature screens.

---

## Device capabilities (important)

1. Rotation writes `Settings.System.USER_ROTATION` and disables `ACCELEROMETER_ROTATION`. It requires **`WRITE_SETTINGS`**.

---

## UI and e-ink constraints

- Use primarily `InkPaper` and `InkBlack`. **Avoid large gray fills** because they leave visible ghosting.
- Use titles such as `SENDER.` and `MENU.`. Avoid vague labels like DEFAULT or CONTROL.
- **No ripples**. Keep animation minimal and use **manual pagination** for lists without inertial scrolling.
- Prepare shortcut keys and icons early on cold start using bootstrap and `MonoIconCache` to prevent icons appearing late.
- Koboyo icons and animal decorations are **bundled assets**. Never download them over HTTP at runtime.
- Store screenshots and other product images under **`docs/images/`**. Keep the repository root clear.

---

## Assets and scripts

| Path | Description |
|------|------|
| `app/src/main/assets/koboyo/` | Offline icon catalog and SVGs |
| `app/src/main/assets/home_ornaments/` | Home decoration SVGs |
| `scripts/download_koboyo_icons.py` | Maintenance script for downloading icon assets outside normal runtime |
| `scripts/download_home_ornaments.py` | Maintenance script for decorative assets |

**Do not** rerun download scripts by default during routine feature work.

---

## Editing and validation rules

1. Edit files with patches to preserve uncommitted user changes.
2. After Kotlin or Compose changes, run at least `./gradlew :app:assembleDebug`. Run `:app:assembleRelease` for release signing work.
3. There is **no** reliable emulator substitute for checking e-ink behavior on a physical iReader Ocean 4 Turbo.
4. Prefer a **release APK** on physical devices. Debug and release builds share a package name, so check for signature conflicts when installing over an existing build.
5. If the old `com.kuaner.inkboard` package is still installed with device administrator access, use the following path.
   Settings → App info → Uninstall → **Deactivate and uninstall**. Running `adb uninstall` alone is insufficient.
6. Unless explicitly requested, **do not** commit, push, tag, change GitHub Secrets or publish a release.
7. For users or agents installing an APK, use a release APK with `adb install`, then grant `WRITE_SETTINGS`. **Never** default to instructions for `./gradlew`.

---

## Related repositories

| Project | Description |
|------|------|
| [kuaner/inkBoard](https://github.com/kuaner/inkBoard) | Upstream repository |
| [kuaner/inkflow](https://github.com/kuaner/inkflow) | E-ink news display from the same brand. Shares the upstream release keystore and secret names. |

---

## Quick checklist

```bash
adb devices
adb shell pm path ai.openduo.inkboard
adb shell dumpsys package ai.openduo.inkboard | grep versionName
adb shell appops get ai.openduo.inkboard WRITE_SETTINGS
adb shell am start -n ai.openduo.inkboard/.MainActivity
```
