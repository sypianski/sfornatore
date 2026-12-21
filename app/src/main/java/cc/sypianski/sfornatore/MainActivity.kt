package cc.sypianski.sfornatore

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import cc.sypianski.sfornatore.install.AppLauncher
import cc.sypianski.sfornatore.notify.NewApkWorker
import cc.sypianski.sfornatore.notify.Notifications
import cc.sypianski.sfornatore.permission.StoragePermission
import cc.sypianski.sfornatore.ui.AppListScreen
import cc.sypianski.sfornatore.ui.MainViewModel
import cc.sypianski.sfornatore.ui.SettingsScreen
import cc.sypianski.sfornatore.ui.theme.SfornatoreTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op */ }

    private val openSystemSettings =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            vm.refreshPermission()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.ensureChannel(this)
        NewApkWorker.schedule(this)
        maybeRequestNotificationsPermission()
        // Na pierwszym planie stan Syncthinga odświeża się co kilkanaście sekund (pierwsze sprawdzenie robi onResume).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(SYNC_POLL_MS)
                    vm.refreshSync()
                }
            }
        }
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            SfornatoreTheme(themeMode = state.themeMode, fontScale = state.fontScale) {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(
                        state = state,
                        onBack = { showSettings = false },
                        onSetFolder = { vm.setFolderPath(it) },
                        onGrantPermission = {
                            openSystemSettings.launch(StoragePermission.requestIntent(this))
                        },
                        onSetTheme = { vm.setThemeMode(it) },
                        onSetFontScale = { vm.setFontScale(it) },
                        onUnignore = { vm.unignorePackage(it) },
                        onSetSyncthing = { url, key -> vm.setSyncthing(url, key) },
                        onResetSyncthingPin = { vm.resetSyncthingPin() },
                    )
                } else {
                    AppListScreen(
                        state = state,
                        onGrantPermission = {
                            openSystemSettings.launch(StoragePermission.requestIntent(this))
                        },
                        onRefresh = { vm.refreshByUser() },
                        onOpenSettings = { showSettings = true },
                        onInstall = { build, app -> vm.install(build.file, app.label, app.folderName) },
                        onInstallAll = { vm.installAll() },
                        onIgnore = { app -> vm.ignorePackage(app.packageName) },
                        onUnignore = { app -> vm.unignorePackage(app.packageName) },
                        onDeleteFolder = { app -> vm.deleteAppFolder(app.folderName) },
                        onOpenApp = { app -> AppLauncher.open(this, app.packageName) },
                        onOpenSyncthing = { AppLauncher.openSyncthing(this, state.syncthingUrl) },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshPermission()
        vm.rescan()
    }

    private fun maybeRequestNotificationsPermission() {
        if (VERSION.SDK_INT < VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private companion object {
        const val SYNC_POLL_MS = 15_000L
    }
}
