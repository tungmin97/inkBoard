package ai.openduo.inkboard

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.openduo.inkboard.data.AppInfo
import ai.openduo.inkboard.data.AppRepository
import ai.openduo.inkboard.data.BuiltInShortcut
import ai.openduo.inkboard.data.IconPickerState
import ai.openduo.inkboard.data.KoboyoIcon
import ai.openduo.inkboard.data.KoboyoIconCategory
import ai.openduo.inkboard.data.KoboyoIconRepository
import ai.openduo.inkboard.data.MonoIconCache
import ai.openduo.inkboard.data.PreferencesRepository
import ai.openduo.inkboard.util.OrientationMode
import ai.openduo.inkboard.util.SenderServer
import ai.openduo.inkboard.util.SystemControls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val app = getApplication<InkBoardApp>()
    private val appRepo = AppRepository(application)
    private val prefs = PreferencesRepository(application)
    private val iconRepo = KoboyoIconRepository(application)
    private val senderServer = SenderServer(application)

    private val appsFlow = MutableStateFlow<List<AppInfo>>(emptyList())
    /** Fully resolved home row; never published half-empty from key/apps races. */
    private val homeSlotsFlow = MutableStateFlow(app.homeSlots.value)
    private val homeSlotCountFlow = MutableStateFlow(app.homeSlotCount.value)
    private val mottoFlow = MutableStateFlow(app.motto.value)
    private val orientationFlow = MutableStateFlow(OrientationMode.PORTRAIT)
    private val iconPickerFlow = MutableStateFlow(IconPickerState())
    private val senderFlow = MutableStateFlow(SenderSnapshot())
    private val appsRefreshMutex = Mutex()
    /** Set when refreshApps() is requested while a scan is already running. */
    @Volatile private var appsRefreshPending = false
    private var iconLoadGeneration = 0
    private var senderRequestGeneration = 0

    private val baseUiStateFlow = combine(
        combine(homeSlotsFlow, homeSlotCountFlow, appsFlow, mottoFlow) { slots, slotCount, apps, motto ->
            HomeBundle(slots, slotCount, apps, motto)
        },
        orientationFlow,
        iconPickerFlow,
        app.hiddenPackages
    ) { home, orientation, iconPicker, hidden ->
        val (hiddenApps, visibleApps) = home.apps.partition { it.packageName in hidden }
        LauncherUiState(
            slots = home.slots.map { it?.takeUnless { app -> app.packageName in hidden } },
            homeSlotCount = home.slotCount,
            allApps = visibleApps,
            hiddenApps = hiddenApps.distinctBy { it.packageName },
            motto = home.motto,
            orientation = orientation,
            iconPicker = iconPicker,
            ready = home.slots.any { it != null } || home.apps.isNotEmpty() || app.homeReady.value
        )
    }

    private data class HomeBundle(
        val slots: List<AppInfo?>,
        val slotCount: Int,
        val apps: List<AppInfo>,
        val motto: String
    )

    val uiState: StateFlow<LauncherUiState> = combine(
        baseUiStateFlow,
        senderFlow
    ) { state, sender ->
        state.copy(sender = sender)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = LauncherUiState(
            slots = app.homeSlots.value.map { it?.takeUnless { item -> item.packageName in app.hiddenPackages.value } },
            homeSlotCount = app.homeSlotCount.value,
            motto = app.motto.value,
            ready = app.homeReady.value
        )
    )

    init {
        // Mirror process-level bootstrap as soon as Application finishes it.
        viewModelScope.launch {
            app.homeSlots.collect { slots ->
                if (app.homeReady.value && homeSlotsFlow.value.all { it == null } && slots.any { it != null }) {
                    homeSlotsFlow.value = slots
                    homeSlotCountFlow.value = app.homeSlotCount.value
                    mottoFlow.value = app.motto.value
                }
            }
        }
        viewModelScope.launch {
            // Keep motto in sync when edited elsewhere.
            prefs.motto.collect { mottoFlow.value = it }
        }
        viewModelScope.launch {
            prefs.homeSlotCount.collect { count ->
                if (homeSlotCountFlow.value != count) {
                    homeSlotCountFlow.value = count
                    publishResolvedHomeSlots(appsByKey = appsFlow.value.associateBy { it.key })
                }
            }
        }
        refreshApps()
    }

    /**
     * Rescan launchable apps and re-resolve home slots.
     *
     * Scans PackageManager every time, but only writes into UI StateFlows when
     * the catalog or slot keys actually changed — avoids e-ink redraws on a
     * no-op open of APPS.
     */
    fun refreshApps() {
        viewModelScope.launch {
            if (!appsRefreshMutex.tryLock()) {
                appsRefreshPending = true
                return@launch
            }
            try {
                do {
                    appsRefreshPending = false
                    // 1) First paint only: seed home from process bootstrap.
                    val homeMs = measureTimeMillis {
                        withContext(Dispatchers.IO) {
                            val needHomeSeed = homeSlotsFlow.value.all { it == null }
                            if (needHomeSeed) {
                                val bootstrapped = app.awaitHomeBootstrap()
                                if (bootstrapped.any { it != null }) {
                                    publishHomeIfChanged(bootstrapped, app.motto.value)
                                } else {
                                    publishResolvedHomeSlots()
                                }
                            } else {
                                app.awaitHomeBootstrap()
                            }
                        }
                    }
                    Log.i(TAG, "home slots ready in ${homeMs}ms filled=${homeSlotsFlow.value.count { it != null }}")

                    // 2) Full catalog for the app drawer.
                    var catalogChanged = false
                    var scannedApps: List<AppInfo> = appsFlow.value
                    val fullMs = measureTimeMillis {
                        val apps = appRepo.loadLaunchableApps()
                        scannedApps = apps
                        catalogChanged = !sameAppCatalog(appsFlow.value, apps)
                        if (catalogChanged) {
                            appsFlow.value = apps
                        }
                        // Re-resolve home when catalog changed, or when slots still empty.
                        if (catalogChanged || homeSlotsFlow.value.all { it == null }) {
                            withContext(Dispatchers.IO) {
                                publishResolvedHomeSlots(appsByKey = apps.associateBy { it.key })
                            }
                        }
                    }
                    Log.i(
                        TAG,
                        "full app scan ${fullMs}ms count=${scannedApps.size} catalogChanged=$catalogChanged"
                    )

                    // 3) Slow migrations stay off the critical path.
                    withContext(Dispatchers.IO) {
                        val apps = scannedApps.ifEmpty { appsFlow.value }
                        val keysBefore = prefs.slotKeys.first()
                        prefs.ensureDefaults(appRepo.defaultSlotKeys(apps))
                        val keysAfter = prefs.slotKeys.first()
                        if (keysBefore != keysAfter || homeSlotsFlow.value.all { it == null }) {
                            publishResolvedHomeSlots(appsByKey = apps.associateBy { it.key })
                        }
                    }
                } while (appsRefreshPending)
            } finally {
                appsRefreshMutex.unlock()
                if (appsRefreshPending) refreshApps()
            }
        }
    }

    /** Compare catalogs without Drawable identity (which always differs after a rescan). */
    private fun sameAppCatalog(previous: List<AppInfo>, next: List<AppInfo>): Boolean {
        if (previous.size != next.size) return false
        for (i in previous.indices) {
            if (!sameAppIdentity(previous[i], next[i])) return false
        }
        return true
    }

    private fun sameSlotCatalog(previous: List<AppInfo?>, next: List<AppInfo?>): Boolean {
        if (previous.size != next.size) return false
        for (i in previous.indices) {
            val a = previous[i]
            val b = next[i]
            if (a == null && b == null) continue
            if (a == null || b == null) return false
            if (!sameAppIdentity(a, b)) return false
        }
        return true
    }

    private fun sameAppIdentity(a: AppInfo, b: AppInfo): Boolean =
        a.key == b.key &&
            a.label == b.label &&
            a.canUninstall == b.canUninstall &&
            a.builtInShortcut == b.builtInShortcut &&
            a.customIconPath == b.customIconPath

    private fun publishHomeIfChanged(
        slots: List<AppInfo?>,
        motto: String,
        slotCount: Int = homeSlotCountFlow.value
    ) {
        val mottoNext = motto.trim().ifBlank { PreferencesRepository.DEFAULT_MOTTO }
        val countNext = PreferencesRepository.normalizeSlotCount(slotCount)
        val slotsChanged = !sameSlotCatalog(homeSlotsFlow.value, slots)
        val mottoChanged = mottoFlow.value != mottoNext
        val countChanged = homeSlotCountFlow.value != countNext
        if (!slotsChanged && !mottoChanged && !countChanged) return
        if (mottoChanged) mottoFlow.value = mottoNext
        if (countChanged) homeSlotCountFlow.value = countNext
        if (slotsChanged) {
            homeSlotsFlow.value = slots
            app.publishHomeSlots(slots, mottoNext, countNext)
        } else {
            app.publishHomeSlots(homeSlotsFlow.value, mottoNext, countNext)
        }
    }

    private suspend fun publishResolvedHomeSlots(
        appsByKey: Map<String, AppInfo>? = null
    ) {
        val slotCount = prefs.homeSlotCount.first()
        val keys = prefs.slotKeys.first().take(slotCount)
        val iconPaths = prefs.slotIconPaths.first().take(slotCount)
        val labels = prefs.slotLabels.first().take(slotCount)
        val motto = prefs.motto.first()
        val needed = keys.filterNotNull().filter { appsByKey?.containsKey(it) != true }
        val resolved = if (needed.isEmpty()) {
            emptyMap()
        } else {
            appRepo.resolveByKeys(needed)
        }
        val slots = keys.mapIndexed { index, key ->
            key?.let { packageKey ->
                val base = appsByKey?.get(packageKey) ?: resolved[packageKey]
                base?.copy(
                    customIconPath = iconPaths.getOrNull(index),
                    label = labels.getOrNull(index) ?: base.label
                )
            }
        }
        // Pad to slotCount if storage was shorter (should not happen with MAX keys).
        val padded = if (slots.size < slotCount) {
            slots + List(slotCount - slots.size) { null }
        } else {
            slots
        }
        if (sameSlotCatalog(homeSlotsFlow.value, padded) &&
            homeSlotCountFlow.value == slotCount &&
            mottoFlow.value == motto.trim().ifBlank { PreferencesRepository.DEFAULT_MOTTO }
        ) {
            return
        }
        val density = getApplication<Application>().resources.displayMetrics.density
        val warmPx = (68f * density).toInt().coerceAtLeast(48)
        withContext(Dispatchers.IO) {
            padded.forEach { slotApp ->
                if (slotApp != null && slotApp.builtInShortcut == null) {
                    MonoIconCache.prewarm(slotApp, warmPx, getApplication())
                }
            }
        }
        publishHomeIfChanged(padded, motto, slotCount)
    }

    fun onDisplayRotationChanged(rotation: Int) {
        orientationFlow.value = SystemControls.orientationForRotation(rotation)
    }

    fun setAppHidden(appInfo: AppInfo, hidden: Boolean) {
        if (appInfo.builtInShortcut != null) return
        viewModelScope.launch { prefs.setHidden(appInfo.packageName, hidden) }
    }

    fun requestUninstall(appInfo: AppInfo) = appRepo.requestUninstall(appInfo)

    fun launchApp(appInfo: AppInfo) {
        val ctx = getApplication<Application>()
        when (appInfo.builtInShortcut) {
            BuiltInShortcut.CLEAR_BACKGROUND -> {
                viewModelScope.launch(Dispatchers.IO) {
                    SystemControls.clearBackgroundApps(ctx)
                }
                return
            }
            BuiltInShortcut.LOCK_SCREEN -> {
                SystemControls.lockScreen(ctx)
                return
            }
            null -> Unit
        }
        appRepo.launchApp(appInfo)
    }

    fun assignSlot(index: Int, appInfo: AppInfo) {
        viewModelScope.launch {
            if (index !in 0 until PreferencesRepository.MAX_SLOT_COUNT) return@launch
            prefs.setSlot(index, appInfo.key)
            val iconPaths = prefs.slotIconPaths.first()
            val next = homeSlotsFlow.value.toMutableList()
            while (next.size <= index && next.size < homeSlotCountFlow.value) {
                next += null
            }
            if (index in next.indices) {
                next[index] = appInfo.copy(customIconPath = iconPaths.getOrNull(index))
                homeSlotsFlow.value = next
                app.publishHomeSlots(next, homeSlotCount = homeSlotCountFlow.value)
            }
            // Also ensure it exists in the drawer catalog.
            if (appsFlow.value.none { it.key == appInfo.key }) {
                appsFlow.value = appsFlow.value + appInfo
            }
        }
    }

    fun setSlotLabel(index: Int, label: String) {
        viewModelScope.launch {
            prefs.setSlotLabel(index, label)
            publishResolvedHomeSlots(appsByKey = appsFlow.value.associateBy { it.key })
        }
    }

    fun searchIcons(query: String, page: Int) {
        val q = query.trim()
        if (q.isEmpty()) {
            loadIconPage(iconPickerFlow.value.category, 0)
            return
        }
        val requestGeneration = ++iconLoadGeneration
        viewModelScope.launch {
            // Debounce typing so the e-ink grid is not redrawn on every keystroke.
            if (page == 0) delay(250)
            if (requestGeneration != iconLoadGeneration) return@launch
            val loaded = runCatching { iconRepo.searchPage(q, page) }
            if (requestGeneration != iconLoadGeneration) return@launch
            iconPickerFlow.value = loaded.getOrElse {
                iconPickerFlow.value.copy(loading = false, error = "Could not load icons", query = q)
            }
        }
    }

    fun clearSlot(index: Int) {
        viewModelScope.launch {
            val previous = homeSlotsFlow.value.getOrNull(index)
            prefs.setSlot(index, null)
            val next = homeSlotsFlow.value.toMutableList()
            if (index in next.indices) {
                next[index] = null
                homeSlotsFlow.value = next
                app.publishHomeSlots(next, homeSlotCount = homeSlotCountFlow.value)
            }
            previous?.let { MonoIconCache.invalidate(it.key) }
        }
    }

    fun setMotto(value: String) {
        viewModelScope.launch {
            prefs.setMotto(value)
            mottoFlow.value = value.trim().ifBlank { PreferencesRepository.DEFAULT_MOTTO }
        }
    }

    fun setHomeSlotCount(count: Int) {
        viewModelScope.launch {
            val normalized = PreferencesRepository.normalizeSlotCount(count)
            if (normalized == homeSlotCountFlow.value) return@launch
            prefs.setHomeSlotCount(normalized)
            homeSlotCountFlow.value = normalized
            publishResolvedHomeSlots(appsByKey = appsFlow.value.associateBy { it.key })
        }
    }

    fun loadIconPage(category: KoboyoIconCategory, page: Int) {
        val requestGeneration = ++iconLoadGeneration
        val previous = iconPickerFlow.value
        viewModelScope.launch {
            // Keep the existing grid and pager in place while the next manual
            // page is read. On e-ink, replacing it with a loading screen is a
            // conspicuous flash and makes the navigation controls jump away.
            iconPickerFlow.value = previous.copy(
                category = category,
                page = page.coerceAtLeast(0),
                loading = true,
                error = null
            )
            val loaded = runCatching { iconRepo.loadPage(category, page) }
            if (requestGeneration != iconLoadGeneration) return@launch
            iconPickerFlow.value = loaded.getOrElse {
                previous.copy(
                    category = category,
                    page = page.coerceAtLeast(0),
                    loading = false,
                    error = "Could not load icons"
                )
            }
        }
    }

    fun setSlotIcon(index: Int, icon: KoboyoIcon) {
        viewModelScope.launch {
            // Bundled asset path only — no network download.
            val localPath = icon.localPath ?: iconRepo.resolveIconPath(icon)
            if (localPath.isNullOrBlank()) return@launch
            prefs.setSlotIcon(index, localPath)
            val current = homeSlotsFlow.value.getOrNull(index) ?: return@launch
            MonoIconCache.invalidate(current.key)
            val updated = current.copy(customIconPath = localPath)
            val density = getApplication<Application>().resources.displayMetrics.density
            val warmPx = (68f * density).toInt().coerceAtLeast(48)
            withContext(Dispatchers.IO) {
                MonoIconCache.prewarm(updated, warmPx, getApplication())
            }
            val next = homeSlotsFlow.value.toMutableList()
            if (index in next.indices) {
                next[index] = updated
                homeSlotsFlow.value = next
                app.publishHomeSlots(next)
            }
        }
    }

    fun setOrientation(mode: OrientationMode) {
        val ctx = getApplication<Application>()
        SystemControls.setOrientationMode(ctx, mode)
    }

    fun openSystemSettings() = SystemControls.openSystemSettings(getApplication())

    fun startSender() {
        val request = ++senderRequestGeneration
        if (senderFlow.value.running || senderFlow.value.loading) return
        senderFlow.value = SenderSnapshot(loading = true)
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { senderServer.start() }
            if (request != senderRequestGeneration) {
                senderServer.stop()
                return@launch
            }
            senderFlow.value = result.fold(
                onSuccess = { info ->
                    SenderSnapshot(
                        running = true,
                        port = info.port,
                        url = info.url
                    )
                },
                onFailure = { error ->
                    SenderSnapshot(error = error.message ?: "Could not start file transfer")
                }
            )
        }
    }

    fun stopSender() {
        senderRequestGeneration += 1
        senderServer.stop()
        senderFlow.value = SenderSnapshot()
    }

    override fun onCleared() {
        senderRequestGeneration += 1
        senderServer.stop()
        super.onCleared()
    }

    companion object {
        private const val TAG = "InkBoardBoot"
    }
}
