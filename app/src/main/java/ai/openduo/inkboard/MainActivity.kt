package ai.openduo.inkboard

import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import ai.openduo.inkboard.ui.LauncherActions
import ai.openduo.inkboard.ui.home.LauncherHome
import ai.openduo.inkboard.ui.theme.InkBoardTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private var uiAttached = false
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            // A 180° turn can leave the window dimensions unchanged.
            if (window.decorView.display?.displayId == displayId) syncRotation()
        }
    }
    private val hideStatusBar = Runnable {
        if (hasWindowFocus()) {
            WindowCompat.getInsetsController(window, window.decorView)
                .hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        // Some firmware leaves the bar visible after a swipe without a focus change.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { _, insets ->
            window.decorView.removeCallbacks(hideStatusBar)
            if (hasWindowFocus() && insets.isVisible(WindowInsetsCompat.Type.statusBars())) {
                window.decorView.postDelayed(hideStatusBar, 2500L)
            }
            insets
        }
        // Do not compose an empty desktop first. Wait for the process-level
        // home bootstrap (keys + labels + monochrome icons) so the first frame
        // already has shortcuts. Theme window background covers the brief wait.
        lifecycleScope.launch {
            (application as InkBoardApp).awaitHomeBootstrap()
            setContent {
                InkBoardTheme {
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    val actions = remember(viewModel) {
                        LauncherActions(
                            onLaunch = viewModel::launchApp,
                            onSetAppHidden = viewModel::setAppHidden,
                            onUninstall = viewModel::requestUninstall,
                            onAssignSlot = viewModel::assignSlot,
                            onClearSlot = viewModel::clearSlot,
                            onSetMotto = viewModel::setMotto,
                            onSetHomeSlotCount = viewModel::setHomeSlotCount,
                            onLoadIconPage = viewModel::loadIconPage,
                            onSetSlotIcon = viewModel::setSlotIcon,
                            onSetSlotLabel = viewModel::setSlotLabel,
                            onSearchIcons = viewModel::searchIcons,
                            onRefreshApps = viewModel::refreshApps,
                            onOrientation = viewModel::setOrientation,
                            onOpenSystemSettings = viewModel::openSystemSettings,
                            onStartSender = viewModel::startSender,
                            onStopSender = viewModel::stopSender
                        )
                    }
                    LauncherHome(
                        state = state,
                        actions = actions,
                        modifier = Modifier
                            .fillMaxSize()
                            // The swipe-down status bar overlays the header without moving it.
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                            )
                            .displayCutoutPadding()
                    )
                }
            }
            uiAttached = true
            viewModel.refreshApps()
        }
    }

    private fun syncRotation() {
        window.decorView.display?.let { viewModel.onDisplayRotationChanged(it.rotation) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        window.decorView.removeCallbacks(hideStatusBar)
        if (hasFocus) {
            syncRotation()
            hideStatusBar.run()
        }
    }

    override fun onResume() {
        super.onResume()
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, null)
        syncRotation()
        if (!uiAttached) return
        // Home shortcuts are process-cached; refresh keeps the drawer catalog
        // current without clearing the desktop snapshot first.
        viewModel.refreshApps()
    }

    override fun onPause() {
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Let Compose BackHandler (for example, the app picker) consume the
        // event first. When no page-level handler is active, keep launcher
        // behavior by moving the task behind the current home surface.
        if (!onBackPressedDispatcher.hasEnabledCallbacks()) {
            moveTaskToBack(true)
        } else {
            onBackPressedDispatcher.onBackPressed()
        }
    }
}
