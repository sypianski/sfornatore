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
    /** Aplikacje bez ignorowanych: najpierw te do zainstalowania, potem reszta, w grupach A–Z. */
    val apps: List<AppEntry> = emptyList(),
    /** Wszystkie zeskanowane (bez filtra) — potrzebne w SettingsScreen do listy ignorowanych. */
    val allApps: List<AppEntry> = emptyList(),
    val scanning: Boolean = false,
    val error: UiText? = null,
    val themeMode: ThemeMode = ThemeMode.COLOR,
    val fontScale: Float = 1.0f,
    val ignoredPackages: Set<String> = emptySet(),
    /** TASK-20: zeskanowane aplikacje, których nie śledzimy na tym urządzeniu (sekcja „Nie śledzone”), A–Z. */
    val ignoredApps: List<AppEntry> = emptyList(),
    /** Buildy nowo wykryte (nieznane wcześniej ani nie zainstalowane). */
    val freshBuilds: Set<String> = emptySet(),
    val syncStatus: SyncStatus = SyncStatus.Checking,
    val syncthingUrl: String = Settings.DEFAULT_SYNCTHING_URL,
    val syncthingApiKey: String = "",
    /** TASK-17: aplikacje, które w tej wizycie na liście poszły do instalacji; zostają w „Do zainstalowania”, nawet gdy już zainstalowane. */
    val pinnedFolders: Set<String> = emptySet(),
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = Settings(app)
    private val scanner = ApkScanner(app)
    private val installer = ApkInstaller(app)
    private val seen = SeenBuilds(app)
    private val syncthing = SyncthingClient()
    private var syncJob: Job? = null

    /** TASK-17: instalacje czekające na systemowy dialog — po kolei, jedna sesja naraz. */
    private val installQueue = ArrayDeque<Pair<File, String>>()
    private var installing = false

    private val _state = MutableStateFlow(UiState(hasPermission = StoragePermission.isGranted()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val folderPath: StateFlow<String> = settings.folderPath
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings.defaultPath())

    init {
        // Ścieżka folderu → rescan.
        settings.folderPath
            .onEach { path ->
                _state.value = _state.value.copy(folderPath = path)
                if (_state.value.hasPermission) rescan()
            }
            .launchIn(viewModelScope)

        // Motyw + skala fontu.
        combine(settings.themeMode, settings.fontScale) { mode, scale -> mode to scale }
            .onEach { (mode, scale) ->
                _state.value = _state.value.copy(themeMode = mode, fontScale = scale)
            }
            .launchIn(viewModelScope)

        // Ignored packages — re-applikuje filtr do bieżącego allApps.
        settings.ignoredPackages
            .onEach { ignored ->
                _state.value = recompute(_state.value.copy(ignoredPackages = ignored))
            }
            .launchIn(viewModelScope)

        // Adres i klucz API Syncthinga → od razu nowe sprawdzenie stanu.
        combine(settings.syncthingUrl, settings.syncthingApiKey) { url, key -> url to key }
            .onEach { (url, key) ->
                _state.value = _state.value.copy(syncthingUrl = url, syncthingApiKey = key)
                refreshSync()
            }
            .launchIn(viewModelScope)

        // Udana instalacja → lista skanuje się sama, więc zamiast „Zainstaluj" pojawia się „Otwórz".
        // Wynik systemu: sukces → przeskan i następna z kolejki; błąd albo anulowanie → kolejka się urywa.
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

    /** Składa [UiState.apps] z allApps: bez ignorowanych, do zainstalowania na górze, reszta A–Z. */
    private fun recompute(s: UiState): UiState {
        val visible = s.allApps.filterNot { it.packageName in s.ignoredPackages }
        val ignoredApps = s.allApps
            .filter { it.packageName in s.ignoredPackages }
            .sortedBy { it.label.lowercase() }
        // TASK-17: przypięte zostają w grupie „Do zainstalowania” (sortowanie A–Z w grupie, więc nic nie skacze).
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

    /** Zapomina przypięty certyfikat GUI; następne sprawdzenie przypnie bieżący. */
    fun resetSyncthingPin() {
        viewModelScope.launch {
            settings.setSyncthingPin("")
            refreshSync()
        }
    }

    /** Pyta Syncthinga o stan; nowe pytanie unieważnia poprzednie, które jeszcze trwa. */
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
     * TASK-20: „Nie śledź na tym urządzeniu”: pakiet od razu znika z listy i ląduje w „Nie śledzone”;
     * [pauseDownloads] dopisuje jeszcze wzorzec w ignorowanych Syncthinga. Droga powrotna: „Śledź”.
     */
    fun requestIgnore(app: AppEntry, pauseDownloads: Boolean) {
        viewModelScope.launch {
            settings.ignore(app.packageName)
            if (pauseDownloads) setDownloadsPaused(app.folderName, true)
        }
    }

    /** „Śledź”: zdejmuje z ignorowanych; jeśli wstrzymaliśmy pobieranie w Syncthingu, wznawia je. */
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

    /** Fizycznie usuwa folder z APK-ami i re-skanuje. Nieodwracalne. */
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
                // Fresh = nieznany wcześniej klucz build'u.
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

    /** Pojedyncza instalacja z wiersza; aplikacja zostaje przypięta w „Do zainstalowania”. */
    fun install(file: File, displayName: String, folderName: String) {
        pin(listOf(folderName))
        enqueue(listOf(file to displayName))
    }

    /** TASK-17: „Zainstaluj wszystko” — najnowszy build każdej aplikacji z czymś do zainstalowania, po kolei. */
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

    /** Odświeżenie na żądanie zwalnia przypięte — lista układa się od nowa. */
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

/** Komunikat wyjątku, a gdy go brak — napis z zasobów. */
private fun String?.toUiText(@androidx.annotation.StringRes fallback: Int): UiText =
    if (this != null) UiText.Raw(this) else UiText.res(fallback)
