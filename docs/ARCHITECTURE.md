# InkBoard project architecture

Last updated 2026-12-16

This document explains how the current code divides responsibilities, how state flows through the app and how to maintain it. The refactor gives each feature a single owner and keeps e-ink interaction separate from system controls.

## Refactoring results

The original `LauncherHome.kt` contained the home screen, menu, app drawer, icon picker, Sender and all shared controls in over 3,000 lines. It now handles only routing and page-level state. Feature screens are organized by domain.

The current structure is shown below.

```text
ai.openduo.inkboard
├── MainActivity.kt                 Android entry point for lifecycle management and Compose setup
├── LauncherViewModel.kt            Coordinates state without Compose UI
├── LauncherUiState.kt              Read-only state model for Compose
├── data/
│   ├── AppRepository.kt             App discovery and launching through PackageManager
│   ├── PreferencesRepository.kt     DataStore for shortcuts and home text
│   ├── KoboyoIconRepository.kt      Offline Koboyo icon catalog bundled in assets
│   └── AppInfo.kt                   Models for apps and built-in shortcuts
├── ui/
│   ├── LauncherActions.kt           Contract for user actions and callbacks from screens to the ViewModel
│   ├── components/
│   │   ├── InkComponents.kt         Monochrome icons, SVGs and ripple-free taps
│   │   └── UiPrimitives.kt          Page frames, headers, pagination, app icons and rules
│   ├── home/
│   │   ├── LauncherHome.kt          Routing and page-level navigation state
│   │   ├── HomeScreen.kt            Home screen, clock and eight-slot grid by default
│   │   └── MottoEditor.kt           Home text editor
│   ├── apps/AppDrawerScreen.kt      App drawer and shortcut management
│   ├── icons/IconPickerScreen.kt    Categories, subcategories, manual paging and icon selection
│   ├── controls/ControlScreen.kt    Rotation, system settings and home controls
│   ├── sender/SenderScreen.kt       Sender screen and QR code on the reader
│   └── theme/                       Black-and-white palette, fonts and system bars
├── util/
│   ├── SystemControls.kt            Platform calls for rotation, screen locking and background app cleanup
│   ├── SenderServer.kt               Temporary HTTP server, chunked uploads and file publication
│   └── SenderWebPage.kt              HTML, CSS and JavaScript for the Sender browser client
└── admin/                            Device administrator receiver
```

## State and dependency direction

```mermaid
flowchart TD
    A[MainActivity] --> B[LauncherViewModel]
    B --> C[LauncherUiState]
    B --> D[LauncherActions]
    C --> E[LauncherHome routing]
    D --> E
    E --> F[Home]
    E --> G[Apps / Icons]
    E --> H[Controls]
    E --> J[Sender]
    F --> K[Shared UI components]
    G --> K
    H --> K
    J --> K
    B --> L[Data repositories]
    B --> M[SystemControls]
    B --> N[SenderServer]
    L --> O[DataStore / PackageManager]
```

Dependencies run in one direction.

- Screens read `LauncherUiState` and send user actions through `LauncherActions`. They never access DataStore or PackageManager directly.
- `LauncherViewModel` translates actions into repository or platform calls and merges the results back into StateFlow.
- `data` handles persistence and data source adapters. `util` handles Android platform features and the temporary transfer service.
- Shared UI lives in `ui/components`. Feature screens can use these components, which must remain independent of individual screens.
- `LauncherHome` centralizes navigation. When adding a screen, add only its route state and a branch here. Keep business logic out of the root file.

## A user action from start to finish

Consider assigning an app to a shortcut in APPS.

1. `LauncherHome` opens `AppDrawer` with the selected slot and current state.
2. The user taps + beside an app. The screen passes the slot and app to `LauncherActions.onAssignSlot`.
3. `LauncherViewModel.assignSlot()` saves the app key through `PreferencesRepository.setSlot()`.
4. The ViewModel reads the icon paths and updates the selected slot in `homeSlotsFlow`.
5. `InkBoardApp.publishHomeSlots()` updates the cached home screen, and the ViewModel adds the app to the drawer catalog if needed.

## What belongs in each layer

### Screen layer `ui/*`

Screens handle layout, temporary selections and user actions. Use `rememberSaveable` for UI state such as the page number, selected tab or whether a screen is open. Never open sockets, read providers or write to DataStore inside a composable.

E-ink screens must keep fixed grids, manual pagination and high-contrast black and white. Avoid scrolling, ripples and continuous animation. Keep the page structure and pagination controls visible during loading.

### State layer `LauncherViewModel.kt` / `LauncherUiState.kt`

The ViewModel coordinates work. Keep repository responsibilities in repositories. Add new feature state to `LauncherUiState` and user actions to `LauncherActions`. Use `viewModelScope` for asynchronous work and the IO dispatcher for blocking provider, PackageManager and file operations.

If a feature’s state and side effects grow substantially, extract a feature controller or use case first. Have the ViewModel combine its StateFlow to keep private state manageable.

### Data and platform layers

- `AppRepository` lists and launches apps.
- `PreferencesRepository` stores shortcuts and home text.
- `KoboyoIconRepository` reads the icon catalog and SVGs only from `assets/koboyo/`. The maintenance script `scripts/download_koboyo_icons.py` downloads about 50 per category in advance. No network access is needed at runtime.
- `SystemControls` handles rotation, screen locking, background app cleanup and system settings.
- `SenderServer` manages socket lifetime, HTTP requests, temporary chunk files and publication through MediaStore.
- The Sender web page lives in `SenderWebPage.kt`. Styling changes should leave server lifecycle code untouched.

## Steps for adding a feature

1. Identify the domain first. Choose Home, Apps, Controls, Sender or the data and platform layers.
2. Create a screen file under the appropriate `ui/<feature>` directory. Put shared visual behavior in `ui/components` and reuse existing headers and pagers.
3. Add read-only state to `LauncherUiState` and user actions to `LauncherActions`.
4. Call existing repositories or platform adapters from `LauncherViewModel`. For new external capabilities, create an adapter before connecting it to the ViewModel.
5. Add open and back navigation to `LauncherHome`. Specify exactly when to apply any hardware changes triggered on exit.
6. Update this file and the relevant feature documentation, then build, install and run regression checks on the device.

## Validation checklist

For every change to architecture or screen behavior, run at least the following commands.

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On the device, check Home, MENU, manual pagination in APPS, loading states between icon pages, Sender startup and shutdown, and the URL encoded in the QR code.

There is currently no separate unit test module. Verify e-ink display behavior on a physical iReader Ocean 4 Turbo. A standard Android emulator cannot reproduce the panel’s behavior.
