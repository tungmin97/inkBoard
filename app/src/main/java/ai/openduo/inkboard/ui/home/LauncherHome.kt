package ai.openduo.inkboard.ui.home

import ai.openduo.inkboard.ui.LauncherActions
import ai.openduo.inkboard.ui.apps.AppDrawer
import ai.openduo.inkboard.ui.apps.AppLauncherPage
import ai.openduo.inkboard.ui.components.formatCurrentTime
import ai.openduo.inkboard.ui.components.formatHomeDateParts
import ai.openduo.inkboard.util.readSystemMetrics
import ai.openduo.inkboard.ui.controls.ControlPage
import ai.openduo.inkboard.ui.icons.IconPicker
import ai.openduo.inkboard.ui.sender.SenderPage

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ai.openduo.inkboard.LauncherUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun LauncherHome(
    state: LauncherUiState,
    actions: LauncherActions,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val motto = state.motto
    var appLauncher by rememberSaveable { mutableStateOf(false) }
    var shortcutEditor by rememberSaveable { mutableStateOf(false) }
    var controls by rememberSaveable { mutableStateOf(false) }
    var hiddenApps by rememberSaveable { mutableStateOf(false) }
    var hiddenPage by rememberSaveable { mutableIntStateOf(0) }
    var sender by rememberSaveable { mutableStateOf(false) }
    var mottoEditor by rememberSaveable { mutableStateOf(false) }
    var iconPicker by rememberSaveable { mutableStateOf(false) }
    var renameEditor by rememberSaveable { mutableStateOf(false) }
    var editingSlot by rememberSaveable { mutableIntStateOf(0) }
    var drawerPage by rememberSaveable { mutableIntStateOf(0) }
    var launcherPage by rememberSaveable { mutableIntStateOf(0) }
    var currentTime by rememberSaveable { mutableStateOf(formatCurrentTime()) }
    var currentDateParts by remember { mutableStateOf(formatHomeDateParts()) }
    var systemMetrics by remember { mutableStateOf(readSystemMetrics(context)) }

    val closeSender: () -> Unit = {
        sender = false
        actions.onStopSender()
    }

    val openShortcutEditor: (Int) -> Unit = { slot ->
        editingSlot = slot
        drawerPage = 0
        shortcutEditor = true
        actions.onRefreshApps()
    }

    LaunchedEffect(sender) {
        if (sender) actions.onStartSender()
    }

    LaunchedEffect(state.hiddenApps.isEmpty(), state.ready) {
        if (state.ready && state.allApps.isNotEmpty() && state.hiddenApps.isEmpty()) hiddenApps = false
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            currentTime = formatCurrentTime()
            currentDateParts = formatHomeDateParts()
            systemMetrics = readSystemMetrics(context)
            val untilNextMinute = 60_000L - (System.currentTimeMillis() % 60_000L)
            delay(untilNextMinute.coerceAtLeast(1_000L))
        }
    }

    BackHandler(
        enabled = sender || appLauncher || shortcutEditor ||
            controls || mottoEditor || iconPicker || renameEditor
    ) {
        when {
            sender -> closeSender()
            renameEditor -> renameEditor = false
            iconPicker -> iconPicker = false
            mottoEditor -> mottoEditor = false
            shortcutEditor -> shortcutEditor = false
            appLauncher -> appLauncher = false
            hiddenApps -> hiddenApps = false
            controls -> controls = false
        }
    }

    when {
        sender -> SenderPage(
            snapshot = state.sender,
            onBack = closeSender,
            onRetry = actions.onStartSender,
            onStop = actions.onStopSender,
            modifier = modifier
        )

        renameEditor -> RenameEditor(
            slot = editingSlot,
            originalLabel = state.slots.getOrNull(editingSlot)?.let { slotApp ->
                state.allApps.firstOrNull { it.key == slotApp.key }?.label ?: slotApp.label
            }.orEmpty(),
            initial = state.slots.getOrNull(editingSlot)?.label.orEmpty(),
            onSave = { name ->
                actions.onSetSlotLabel(editingSlot, name)
                renameEditor = false
            },
            onBack = { renameEditor = false },
            modifier = modifier
        )

        iconPicker -> IconPicker(
            state = state,
            slot = editingSlot,
            onCategory = { category -> actions.onLoadIconPage(category, 0) },
            onPage = { page ->
                if (state.iconPicker.query.isNotBlank()) {
                    actions.onSearchIcons(state.iconPicker.query, page)
                } else {
                    actions.onLoadIconPage(state.iconPicker.category, page)
                }
            },
            onSearch = { q -> actions.onSearchIcons(q, 0) },
            onSelectIcon = { icon ->
                actions.onSetSlotIcon(editingSlot, icon)
                iconPicker = false
            },
            onBack = { iconPicker = false },
            modifier = modifier
        )

        mottoEditor -> MottoEditor(
            initial = motto,
            onSave = { edited ->
                if (edited != motto) actions.onSetMotto(edited)
                mottoEditor = false
            },
            onBack = { mottoEditor = false },
            modifier = modifier
        )

        hiddenApps -> AppLauncherPage(
            apps = state.hiddenApps,
            page = hiddenPage,
            onPageChange = { hiddenPage = it },
            onSelect = { actions.onSetAppHidden(it, false) },
            onHide = null,
            onUninstall = null,
            onBack = { hiddenApps = false },
            modifier = modifier
        )

        appLauncher -> AppLauncherPage(
            apps = state.allApps,
            page = launcherPage,
            onPageChange = { launcherPage = it },
            onHide = { actions.onSetAppHidden(it, true) },
            onUninstall = actions.onUninstall,
            onSelect = { app ->
                appLauncher = false
                actions.onLaunch(app)
            },
            onBack = { appLauncher = false },
            modifier = modifier
        )

        shortcutEditor -> AppDrawer(
            slots = state.slots,
            apps = state.allApps,
            selectedSlot = editingSlot,
            onSelectSlot = { editingSlot = it },
            onLaunch = { app ->
                shortcutEditor = false
                actions.onLaunch(app)
            },
            onAddShortcut = { app -> actions.onAssignSlot(editingSlot, app) },
            onClearSlot = { actions.onClearSlot(editingSlot) },
            onRenameSlot = { renameEditor = true },
            onOpenIconPicker = {
                iconPicker = true
                actions.onLoadIconPage(state.iconPicker.category, 0)
            },
            page = drawerPage,
            onPageChange = { drawerPage = it },
            onBack = { shortcutEditor = false },
            modifier = modifier
        )

        controls -> ControlPage(
            state = state,
            actions = actions,
            onOpenMotto = { mottoEditor = true },
            onOpenApps = { openShortcutEditor(0) },
            onOpenHidden = { hiddenPage = 0; hiddenApps = true },
            onBack = { controls = false },
            modifier = modifier
        )

        else -> HomeSurface(
            state = state,
            actions = actions,
            time = currentTime,
            dateParts = currentDateParts,
            metrics = systemMetrics,
            motto = motto,
            onOpenApps = {
                launcherPage = 0
                appLauncher = true
                actions.onRefreshApps()
            },
            onEditSlot = { openShortcutEditor(it) },
            onOpenMotto = { mottoEditor = true },
            onOpenSender = { sender = true },
            onOpenControls = { controls = true },
            modifier = modifier
        )
    }
}
