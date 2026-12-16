package ai.openduo.inkboard.ui

import ai.openduo.inkboard.data.AppInfo
import ai.openduo.inkboard.data.KoboyoIcon
import ai.openduo.inkboard.data.KoboyoIconCategory
import ai.openduo.inkboard.util.OrientationMode

/** User intents shared by the root compositor and feature pages. */
class LauncherActions(
    val onLaunch: (AppInfo) -> Unit,
    val onSetAppHidden: (AppInfo, Boolean) -> Unit,
    val onUninstall: (AppInfo) -> Unit,
    val onAssignSlot: (Int, AppInfo) -> Unit,
    val onClearSlot: (Int) -> Unit,
    val onSetMotto: (String) -> Unit,
    /** Home density: 4 / 8 / 12 / 16 / 24 visible shortcut slots. */
    val onSetHomeSlotCount: (Int) -> Unit,
    val onLoadIconPage: (KoboyoIconCategory, Int) -> Unit,
    val onSetSlotIcon: (Int, KoboyoIcon) -> Unit,
    val onSetSlotLabel: (Int, String) -> Unit,
    val onSearchIcons: (String, Int) -> Unit,
    /** Rescan launchable apps when opening APPS; no-op UI update if unchanged. */
    val onRefreshApps: () -> Unit,
    val onOrientation: (OrientationMode) -> Unit,
    val onOpenSystemSettings: () -> Unit,
    val onStartSender: () -> Unit,
    val onStopSender: () -> Unit
)
