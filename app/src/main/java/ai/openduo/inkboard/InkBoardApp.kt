package ai.openduo.inkboard

import android.app.Application
import android.util.Log
import ai.openduo.inkboard.data.AppInfo
import ai.openduo.inkboard.data.AppRepository
import ai.openduo.inkboard.data.MonoIconCache
import ai.openduo.inkboard.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

/**
 * Starts resolving home shortcuts as soon as the process exists, before
 * [MainActivity] has finished composing an empty grid.
 */
class InkBoardApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _homeSlots = MutableStateFlow<List<AppInfo?>>(
        List(PreferencesRepository.DEFAULT_SLOT_COUNT) { null }
    )
    private val _homeSlotCount = MutableStateFlow(PreferencesRepository.DEFAULT_SLOT_COUNT)
    private val _motto = MutableStateFlow(PreferencesRepository.DEFAULT_MOTTO)
    private val _homeReady = MutableStateFlow(false)
    private val _hiddenPackages = MutableStateFlow<Set<String>>(emptySet())
    val hiddenPackages = _hiddenPackages.asStateFlow()

    val homeSlots: StateFlow<List<AppInfo?>> = _homeSlots.asStateFlow()
    val homeSlotCount: StateFlow<Int> = _homeSlotCount.asStateFlow()
    val motto: StateFlow<String> = _motto.asStateFlow()
    val homeReady: StateFlow<Boolean> = _homeReady.asStateFlow()

    private val bootstrapMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        // Kick off before any activity collects UI state.
        appScope.launch {
            bootstrapHomeSlots()
            PreferencesRepository(this@InkBoardApp).hiddenPackages.collect { _hiddenPackages.value = it }
        }
    }

    suspend fun awaitHomeBootstrap(): List<AppInfo?> {
        bootstrapHomeSlots()
        return _homeSlots.value
    }

    private suspend fun bootstrapHomeSlots() = withContext(Dispatchers.IO) {
        bootstrapMutex.withLock {
            if (_homeReady.value) return@withLock
            val prefs = PreferencesRepository(this@InkBoardApp)
            val appRepo = AppRepository(this@InkBoardApp)

            val elapsed = measureTimeMillis {
                if (!_homeReady.value) {
                    val slotCount = prefs.homeSlotCount.first()
                    _hiddenPackages.value = prefs.hiddenPackages.first()
                    val keys = prefs.slotKeys.first().take(slotCount)
                    val iconPaths = prefs.slotIconPaths.first().take(slotCount)
                    val motto = prefs.motto.first()
                    val resolved = appRepo.resolveByKeys(keys.filterNotNull())
                    val slots = keys.mapIndexed { index, key ->
                        key?.let { packageKey ->
                            resolved[packageKey]?.copy(customIconPath = iconPaths.getOrNull(index))
                        }
                    }
                    // Decode monochrome bitmaps off the main thread so the first home
                    // composition can paint icons from cache instead of converting them.
                    val density = resources.displayMetrics.density
                    val warmPx = (68f * density).toInt().coerceAtLeast(48)
                    slots.forEach { slotApp ->
                        if (slotApp != null && slotApp.builtInShortcut == null) {
                            MonoIconCache.prewarm(slotApp, warmPx, this@InkBoardApp)
                        }
                    }
                    _motto.value = motto
                    _homeSlotCount.value = slotCount
                    _homeSlots.value = slots
                    _homeReady.value = true
                }
            }
            Log.i(
                TAG,
                "home bootstrap ${elapsed}ms ready=${slotsReadySummary(_homeSlots.value)}"
            )
        }
    }

    fun publishHomeSlots(
        slots: List<AppInfo?>,
        motto: String? = null,
        homeSlotCount: Int? = null
    ) {
        if (motto != null) _motto.value = motto
        if (homeSlotCount != null) {
            _homeSlotCount.value = PreferencesRepository.normalizeSlotCount(homeSlotCount)
        }
        _homeSlots.value = slots
        _homeReady.value = true
    }

    private fun slotsReadySummary(slots: List<AppInfo?>): String {
        val filled = slots.count { it != null }
        return "$filled/${slots.size}"
    }

    companion object {
        private const val TAG = "InkBoardBoot"
    }
}
