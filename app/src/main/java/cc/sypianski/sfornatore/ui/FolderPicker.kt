package cc.sypianski.sfornatore.ui

import android.content.Context
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.sypianski.sfornatore.R
import cc.sypianski.sfornatore.ui.theme.LocalIsEink
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The list of storages (built-in, SD card) — the level above their root directories. */
private const val VOLUMES = ""

/** Contents of the directory [path]; counters are empty while counting is in progress. */
private data class Listing(
    val path: String,
    val dirs: List<File>,
    val appsIn: Map<File, Int> = emptyMap(),
    val ownApps: Int? = null,
)

/**
 * TASK-18: the picker for the APK folder. It walks directories through java.io.File (we have
 * MANAGE_EXTERNAL_STORAGE), so the result is directly a path for the scanner.
 * System "back" goes one level up, and from the very top closes the picker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPicker(current: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val volumes = remember { storageVolumes(context) }
    // With a single storage the storage list is pointless — the top is its root directory.
    val top = volumes.singleOrNull()?.path ?: VOLUMES
    var path by rememberSaveable {
        mutableStateOf(if (File(current).isDirectory) current else top)
    }
    val parent = parentOf(path, volumes, top)

    BackHandler { if (parent != null) path = parent else onClose() }

    val loaded by produceState<Listing?>(null, path) {
        if (path == VOLUMES) return@produceState
        val dirs = withContext(Dispatchers.IO) { subdirs(File(path)) }
        value = Listing(path, dirs)
        value = withContext(Dispatchers.IO) {
            Listing(
                path = path,
                dirs = dirs,
                appsIn = dirs.associateWith { countApps(subdirs(it)) },
                ownApps = countApps(dirs),
            )
        }
    }
    val listing = loaded?.takeIf { it.path == path }
    val listState = remember(path) { LazyListState() }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = cs.background,
                    scrolledContainerColor = cs.background,
                ),
                title = {
                    Text(stringResource(R.string.picker_title), style = MaterialTheme.typography.displayMedium, color = cs.onBackground)
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel), tint = cs.onSurfaceVariant)
                    }
                },
            )
        },
        bottomBar = {
            if (path != VOLUMES) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(cs.background)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(path, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Text(
                        listing?.ownApps?.let { stringResource(R.string.picker_here, appsLabel(context, it)) } ?: stringResource(R.string.picker_counting),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onPick(path) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.picker_choose_this))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (parent != null) {
                item { PickerRow(Icons.Filled.ArrowUpward, stringResource(R.string.picker_up)) { path = parent } }
            }
            if (path == VOLUMES) {
                items(volumes, key = { it.path }) { volume ->
                    val removable = Environment.isExternalStorageRemovable(volume)
                    PickerRow(
                        icon = if (removable) Icons.Filled.SdCard else Icons.Filled.Smartphone,
                        name = if (removable) stringResource(R.string.picker_sd_card, volume.name) else stringResource(R.string.picker_internal),
                    ) { path = volume.path }
                }
            } else if (listing != null) {
                if (listing.dirs.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.picker_no_subfolders),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                items(listing.dirs, key = { it.path }) { dir ->
                    PickerRow(
                        icon = Icons.Filled.Folder,
                        name = dir.name,
                        detail = listing.appsIn[dir]?.takeIf { it > 0 }?.let { appsLabel(context, it) },
                    ) { path = dir.path }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(icon: ImageVector, name: String, detail: String? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (isEink) 2.dp else 1.dp,
                cs.outlineVariant,
                RoundedCornerShape(if (isEink) 4.dp else 10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (detail != null) {
            Spacer(Modifier.width(8.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = cs.primary)
        }
    }
}

/** Storage root directories: for each of them we cut `/Android/…` off the app's private directory. */
private fun storageVolumes(context: Context): List<File> =
    context.getExternalFilesDirs(null)
        .filterNotNull()
        .map { File(it.absolutePath.substringBefore("/Android/")) }
        .ifEmpty { listOf(Environment.getExternalStorageDirectory()) }

/** One level up, or null when there is nothing above. Outside the storages (e.g. `/sdcard`) it returns to the top. */
private fun parentOf(path: String, volumes: List<File>, top: String): String? {
    if (path == top) return null
    if (volumes.any { it.path == path }) return top
    val parent = File(path).parent ?: return top
    val inside = volumes.any { parent == it.path || parent.startsWith(it.path + "/") }
    return if (inside) parent else top
}

private fun subdirs(dir: File): List<File> =
    dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
        .orEmpty()
        .sortedBy { it.name.lowercase() }

/** Counts like ApkScanner: an app is a subdirectory with at least one APK file. */
private fun countApps(dirs: List<File>): Int =
    dirs.count { dir -> dir.list()?.any { it.endsWith(".apk", ignoreCase = true) } == true }

/** "3 aplikacje" / "3 apps": plurals from resources, in Polish with 1 / 2–4 / 5+ forms. */
private fun appsLabel(context: Context, n: Int): String =
    context.resources.getQuantityString(R.plurals.apps_count, n, n)
