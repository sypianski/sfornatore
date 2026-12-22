package cc.sypianski.sfornatore.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.sypianski.sfornatore.R
import cc.sypianski.sfornatore.data.AppEntry
import cc.sypianski.sfornatore.data.ApkScanner
import cc.sypianski.sfornatore.data.SeenBuilds
import cc.sypianski.sfornatore.data.Settings
import cc.sypianski.sfornatore.data.SyncStatus
import cc.sypianski.sfornatore.data.SyncthingClient
import cc.sypianski.sfornatore.data.ThemeMode
import cc.sypianski.sfornatore.data.UiText
import cc.sypianski.sfornatore.data.hasNewer
import cc.sypianski.sfornatore.install.ApkInstaller
import cc.sypianski.sfornatore.install.InstallResultReceiver
import cc.sypianski.sfornatore.permission.StoragePermission
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiState(
    val folderPath: String = Settings.defaultPath(),
    val hasPermission: Boolean = false,
    /** Apps without the ignored ones: first those to install, then the rest, in A–Z groups. */
    val apps: List<AppEntry> = emptyList(),
    /** All scanned apps (no filter) — needed in SettingsScreen for the ignored list. */
    val allApps: List<AppEntry> = emptyList(),
    val scanning: Boolean = false,
    val error: UiText? = null,
    val themeMode: ThemeMode = ThemeMode.COLOR,
    val fontScale: Float = 1.0f,
    val ignoredPackages: Set<String> = emptySet(),
    /** TASK-20: scanned apps we do not track on this device (the "Not tracked" section), A–Z. */
    val ignoredApps: List<AppEntry> = emptyList(),
    /** Newly detected builds (not known before and not installed). */
    val freshBuilds: Set<String> = emptySet(),
    val syncStatus: SyncStatus = SyncStatus.Checking,
    val syncthingUrl: String = Settings.DEFAULT_SYNCTHING_URL,
    val syncthingApiKey: String = "",
    /** TASK-17: apps that went to installation from the list during this visit; they stay in "To install" even when already installed. */
    val pinnedFolders: Set<String> = emptySet(),
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = Settings(app)
    private val scanner = ApkScanner(app)
    private val installer = ApkInstaller(app)
    private val seen = SeenBuilds(app)
    private val syncthing = SyncthingClient()
    private var syncJob: Job? = null

    /** TASK-17: installs waiting for the system dialog — one by one, one session at a time. */
    private val installQueue = ArrayDeque<Pair<File, String>>()
    private var installing = false

    private val _state = MutableStateFlow(UiState(hasPermission = StoragePermission.isGranted()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val folderPath: StateFlow<String> = settings.folderPath
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings.defaultPath())

    init {
        // Folder path → rescan.
        settings.folderPath
            .onEach { path ->
                _state.value = _state.value.copy(folderPath = path)
                if (_state.value.hasPermission) rescan()
            }
            .launchIn(viewModelScope)

        // Theme + font scale.
        combine(settings.themeMode, settings.fontScale) { mode, scale -> mode to scale }
            .onEach { (mode, scale) ->
                _state.value = _state.value.copy(themeMode = mode, fontScale = scale)
            }
            .launchIn(viewModelScope)

        // Ignored packages — re-applies the filter to the current allApps.
        settings.ignoredPackages
            .onEach { ignored ->
                _state.value = recompute(_state.value.copy(ignoredPackages = ignored))
            }
            .launchIn(viewModelScope)

        // Syncthing address and API key → a new status check right away.
        combine(settings.syncthingUrl, settings.syncthingApiKey) { url, key -> url to key }
            .onEach { (url, key) ->
                _state.value = _state.value.copy(syncthingUrl = url, syncthingApiKey = key)
                refreshSync()
            }
            .launchIn(viewModelScope)

        // Successful install → the list rescans itself, so "Open" appears instead of "Install".
        // System result: success → rescan and the next one in the queue; error or cancel → the queue breaks off.
        InstallResultReceiver.results
            .onEach { result ->
                installing = false
                if (result is InstallResultReceiver.Result.Success) {
                    rescan()
                    startNextInstall()
                } else {
                    installQueue.clear()
                }
            }
            .launchIn(viewModelScope)
    }

    /** Builds [UiState.apps] from allApps: without ignored, to-install on top, the rest A–Z. */
    private fun recompute(s: UiState): UiState {
        val visible = s.allApps.filterNot { it.packageName in s.ignoredPackages }
        val ignoredApps = s.allApps
            .filter { it.packageName in s.ignoredPackages }
            .sortedBy { it.label.lowercase() }
        // TASK-17: pinned ones stay in the "To install" group (sorted A–Z within the group, so nothing jumps).
        val pinned = s.pinnedFolders
        return s.copy(
            ignoredApps = ignoredApps,
            apps = visible.sortedWith(
                compareByDescending<AppEntry> { it.hasNewer || it.folderName in pinned }
                    .thenBy { it.label.lowercase() },
            ),
        )
    }

    fun refreshPermission() {
        val granted = StoragePermission.isGranted()
        val was = _state.value.hasPermission
        _state.value = _state.value.copy(hasPermission = granted)
        if (granted && !was) rescan()
    }

    fun setFolderPath(path: String) {
        val trimmed = path.trim().trimEnd('/')
        if (trimmed.isEmpty()) return
        viewModelScope.launch { settings.setFolderPath(trimmed) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setSyncthing(url: String, apiKey: String) {
        viewModelScope.launch { settings.setSyncthing(url, apiKey) }
    }

    /** Forgets the pinned GUI certificate; the next check pins the current one. */
    fun resetSyncthingPin() {
        viewModelScope.launch {
            settings.setSyncthingPin("")
            refreshSync()
        }
    }

    /** Asks Syncthing for the state; a new query invalidates a previous one that is still running. */
    fun refreshSync() {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            val s = _state.value
            val pinned = settings.syncthingPin.first()
            val status = syncthing.check(s.syncthingUrl, s.syncthingApiKey, s.folderPath, pinned) { fp ->
                viewModelScope.launch { settings.setSyncthingPin(fp) }
            }
            _state.value = _state.value.copy(syncStatus = status)
        }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch { settings.setFontScale(scale) }
    }

    /**
     * TASK-20: "Stop tracking on this device": the package disappears from the list at once and lands in "Not tracked";
     * [pauseDownloads] also adds a pattern to Syncthing's ignores. The way back: "Track".
     */
    fun requestIgnore(app: AppEntry, pauseDownloads: Boolean) {
        viewModelScope.launch {
            settings.ignore(app.packageName)
            if (pauseDownloads) setDownloadsPaused(app.folderName, true)
        }
    }

    /** "Track": removes it from the ignored; if we paused the download in Syncthing, resumes it. */
    fun unignorePackage(packageName: String) {
        viewModelScope.launch {
            settings.unignore(packageName)
            val app = _state.value.allApps.firstOrNull { it.packageName == packageName }
            if (app != null && app.folderName in settings.pausedFolders.first()) {
                setDownloadsPaused(app.folderName, false)
            }
        }
    }

    private suspend fun setDownloadsPaused(folderName: String, paused: Boolean) {
        val s = _state.value
        val pin = settings.syncthingPin.first()
        val error = syncthing.setFolderIgnored(
            s.syncthingUrl, s.syncthingApiKey, s.folderPath, folderName, paused, pin,
        ) { fp -> viewModelScope.launch { settings.setSyncthingPin(fp) } }
        if (error == null) {
            settings.setPaused(folderName, paused)
            refreshSync()
        } else {
            _state.value = _state.value.copy(error = UiText.res(R.string.err_syncthing, error))
        }
    }

    /** Physically deletes the APK folder and rescans. Irreversible. */
    fun deleteAppFolder(folderName: String) {
        viewModelScope.launch {
            try {
                val root = File(_state.value.folderPath)
                val target = File(root, folderName)
                if (target.isDirectory && target.canonicalPath.startsWith(root.canonicalPath + "/")) {
                    target.deleteRecursively()
                }
                rescan()
            } catch (t: Throwable) {
                _state.value = _state.value.copy(error = t.message.toUiText(R.string.err_delete_folder))
            }
        }
    }

    fun rescan() {
        refreshSync()
        val path = _state.value.folderPath
        if (!_state.value.hasPermission) return
        viewModelScope.launch {
            _state.value = _state.value.copy(scanning = true, error = null)
            try {
                val apps = scanner.scan(path)
                val previouslySeen = seen.snapshot()
                val keys = apps.flatMap { app ->
                    app.builds.map { SeenBuilds.key(app.folderName, it.versionCode) }
                }
                // Fresh = a build key not known before.
                val fresh = keys.filterNot { it in previouslySeen }.toSet()
                seen.mark(keys)
                _state.value = recompute(
                    _state.value.copy(
                        allApps = apps,
                        scanning = false,
                        freshBuilds = fresh,
                    ),
                )
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    scanning = false,
                    error = t.message.toUiText(R.string.err_scan),
                )
            }
        }
    }

    /** A single install from a row; the app stays pinned in "To install". */
    fun install(file: File, displayName: String, folderName: String) {
        pin(listOf(folderName))
        enqueue(listOf(file to displayName))
    }

    /** TASK-17: "Install all" — the newest build of each app with something to install, one by one. */
    fun installAll() {
        val s = _state.value
        val targets = s.allApps
            .filterNot { it.packageName in s.ignoredPackages }
            .filter { it.hasNewer }
        val builds = targets.mapNotNull { app -> app.builds.firstOrNull()?.let { app.folderName to (it.file to app.label) } }
        if (builds.isEmpty()) return
        pin(builds.map { it.first })
        enqueue(builds.map { it.second })
    }

    /** A refresh on demand releases the pinned ones — the list is laid out anew. */
    fun refreshByUser() {
        _state.value = recompute(_state.value.copy(pinnedFolders = emptySet()))
        rescan()
    }

    private fun pin(folders: Collection<String>) {
        _state.value = recompute(_state.value.copy(pinnedFolders = _state.value.pinnedFolders + folders))
    }

    private fun enqueue(items: List<Pair<File, String>>) {
        installQueue.addAll(items)
        startNextInstall()
    }

    private fun startNextInstall() {
        if (installing) return
        val (file, displayName) = installQueue.removeFirstOrNull() ?: return
        installing = true
        viewModelScope.launch {
            try {
                installer.install(file, displayName)
            } catch (t: Throwable) {
                installing = false
                installQueue.clear()
                _state.value = _state.value.copy(error = t.message.toUiText(R.string.err_install))
            }
        }
    }
}

/** The exception message, and when there is none — a string from resources. */
private fun String?.toUiText(@androidx.annotation.StringRes fallback: Int): UiText =
    if (this != null) UiText.Raw(this) else UiText.res(fallback)
