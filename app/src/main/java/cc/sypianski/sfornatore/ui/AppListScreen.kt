package cc.sypianski.sfornatore.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cc.sypianski.sfornatore.R
import cc.sypianski.sfornatore.data.AppEntry
import cc.sypianski.sfornatore.data.Build as ApkBuild
import cc.sypianski.sfornatore.data.SeenBuilds
import cc.sypianski.sfornatore.data.SyncStatus
import cc.sypianski.sfornatore.data.UiText
import cc.sypianski.sfornatore.data.asString
import cc.sypianski.sfornatore.data.hasNewer
import cc.sypianski.sfornatore.data.newerBuilds
import cc.sypianski.sfornatore.ui.theme.CrustGold
import cc.sypianski.sfornatore.ui.theme.EmberBright
import cc.sypianski.sfornatore.ui.theme.LocalIsEink
import android.content.Context
import android.text.format.DateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** From this width the list switches to two columns (e.g. Boox NoteAir3C is 930 dp). */
private val WIDE_LIST_MIN_WIDTH = 600.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(
    state: UiState,
    onGrantPermission: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onInstall: (ApkBuild, AppEntry) -> Unit,
    onInstallAll: () -> Unit,
    onIgnore: (AppEntry, Boolean) -> Unit,
    onUnignore: (AppEntry) -> Unit,
    onDeleteFolder: (AppEntry) -> Unit,
    onOpenApp: (AppEntry) -> Unit,
    onOpenSyncthing: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current

    val bgModifier = if (isEink) {
        Modifier.fillMaxSize().background(cs.background)
    } else {
        val emberGlow = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to EmberBright.copy(alpha = 0.16f),
                0.35f to cs.primary.copy(alpha = 0.05f),
                1.0f to cs.background,
            ),
        )
        Modifier.fillMaxSize().background(cs.background).background(emberGlow)
    }

    // Expanded tiles are kept here, not in the tile: the grid must know which one to stretch across both columns.
    var expandedKeys by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var showSyncDialog by rememberSaveable { mutableStateOf(false) }
    // TASK-20: "Not tracked" is collapsed by default; the question about pausing the Syncthing download only when it can be fulfilled.
    var ignoredOpen by rememberSaveable { mutableStateOf(false) }
    var askPause by remember { mutableStateOf<AppEntry?>(null) }
    val canPause = state.syncthingApiKey.isNotBlank() &&
        state.syncStatus !is SyncStatus.NotRunning &&
        state.syncStatus !is SyncStatus.Checking &&
        state.syncStatus !is SyncStatus.Alive

    // TASK-15: apps with something to install sit in a separate section at the top; headers only then.
    // TASK-17: pinned ones (already installed during this visit) stay in that section so they do not jump around.
    val rows = remember(state.apps, state.pinnedFolders, state.ignoredApps, ignoredOpen) {
        val (pending, current) = state.apps.partition { it.hasNewer || it.folderName in state.pinnedFolders }
        buildList {
            if (pending.isNotEmpty()) {
                val toInstall = pending.count { it.hasNewer }
                add(
                    ListRow.Header(
                        "pending",
                        UiText.res(R.string.section_pending, toInstall),
                        withInstallAll = toInstall > 0,
                    ),
                )
                pending.forEach { add(ListRow.Tile(it)) }
                if (current.isNotEmpty()) add(ListRow.Header("current", UiText.res(R.string.section_current, current.size)))
            }
            current.forEach { add(ListRow.Tile(it)) }
            // TASK-20: ignored ones stay at the end of the list, collapsed; "Track" restores them.
            if (state.ignoredApps.isNotEmpty()) {
                add(
                    ListRow.Header(
                        "ignored",
                        UiText.res(R.string.section_ignored, state.ignoredApps.size, if (ignoredOpen) "▴" else "▾"),
                        toggle = true,
                    ),
                )
                if (ignoredOpen) state.ignoredApps.forEach { add(ListRow.Ignored(it)) }
            }
        }
    }

    Box(bgModifier) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    title = {
                        Text(
                            "sfornatore",
                            style = MaterialTheme.typography.displayMedium,
                            color = cs.onBackground,
                        )
                    },
                    actions = {
                        // TASK-14: Syncthing status icon; tapping opens details with an "Open" button.
                        SyncStatusButton(state.syncStatus, onClick = { showSyncDialog = true })
                        IconButton(onClick = onRefresh, enabled = state.hasPermission) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh),
                                tint = if (state.hasPermission) cs.primary else cs.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = cs.onSurfaceVariant,
                            )
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    !state.hasPermission -> PermissionPrompt(
                        folderPath = state.folderPath,
                        onGrant = onGrantPermission,
                        onOpenSettings = onOpenSettings,
                    )
                    state.scanning && state.apps.isEmpty() ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = cs.primary)
                        }
                    state.apps.isEmpty() && state.ignoredApps.isEmpty() -> EmptyMessage(stringOf(R.string.empty))
                    else -> {
                        val tile: @Composable (AppEntry) -> Unit = { app ->
                            AppTile(
                                app = app,
                                freshBuilds = state.freshBuilds,
                                expanded = app.folderName in expandedKeys,
                                onToggle = {
                                    expandedKeys = if (app.folderName in expandedKeys) {
                                        expandedKeys - app.folderName
                                    } else {
                                        expandedKeys + app.folderName
                                    }
                                },
                                onInstall = { build -> onInstall(build, app) },
                                onOpen = { onOpenApp(app) },
                                onIgnore = { if (canPause) askPause = app else onIgnore(app, false) },
                                onDeleteFolder = { onDeleteFolder(app) },
                            )
                        }
                        val rowContent: @Composable (ListRow) -> Unit = { row ->
                            when (row) {
                                is ListRow.Header -> SectionHeader(
                                    row.title,
                                    onInstallAll = if (row.withInstallAll) onInstallAll else null,
                                    onToggle = if (row.toggle) ({ ignoredOpen = !ignoredOpen }) else null,
                                )
                                is ListRow.Tile -> tile(row.app)
                                is ListRow.Ignored -> IgnoredTile(
                                    app = row.app,
                                    onOpen = { onOpenApp(row.app) },
                                    onTrack = { onUnignore(row.app) },
                                )
                            }
                        }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            // TASK-13: from 600 dp two columns, the expanded tile and the header span the full width.
                            if (maxWidth >= WIDE_LIST_MIN_WIDTH) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(
                                        rows,
                                        key = { it.key },
                                        span = { row ->
                                            val full = row is ListRow.Header ||
                                                (row is ListRow.Tile && row.app.folderName in expandedKeys)
                                            GridItemSpan(if (full) maxLineSpan else 1)
                                        },
                                    ) { row -> rowContent(row) }
                                    item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(rows, key = { it.key }) { row -> rowContent(row) }
                                    item { Spacer(Modifier.height(24.dp)) }
                                }
                            }
                        }
                    }
                }
                if (state.error != null) {
                    Text(
                        state.error.asString(),
                        color = cs.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(16.dp).align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
    askPause?.let { app ->
        PauseDownloadsDialog(
            app = app,
            onJustIgnore = { askPause = null; onIgnore(app, false) },
            onPause = { askPause = null; onIgnore(app, true) },
            onDismiss = { askPause = null },
        )
    }
    if (showSyncDialog) {
        SyncDialog(
            status = state.syncStatus,
            url = state.syncthingUrl,
            onOpen = { showSyncDialog = false; onOpenSyncthing() },
            onDismiss = { showSyncDialog = false },
        )
    }
}

/** A list row: a section header or an app tile. */
private sealed interface ListRow {
    val key: String

    data class Header(
        val id: String,
        val title: UiText,
        /** TASK-17: the "To install" header carries the "Install all" button. */
        val withInstallAll: Boolean = false,
        /** TASK-20: the "Not tracked" header collapses and expands the section. */
        val toggle: Boolean = false,
    ) : ListRow {
        override val key get() = "header:$id"
    }

    data class Tile(val app: AppEntry) : ListRow {
        override val key get() = app.folderName
    }

    data class Ignored(val app: AppEntry) : ListRow {
        override val key get() = "ignored:${app.folderName}"
    }
}

@Composable
private fun SectionHeader(title: UiText, onInstallAll: (() -> Unit)? = null, onToggle: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onToggle != null) Modifier.clickable { onToggle() } else Modifier)
            .padding(start = 4.dp, top = 6.dp, bottom = if (onToggle != null) 6.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.asString(),
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        // TASK-17: "Install all" at the very top, next to the section header.
        if (onInstallAll != null) {
            Button(
                onClick = onInstallAll,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(if (isEink) 4.dp else 12.dp),
            ) {
                Text(stringResource(R.string.install_all), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

// TASK-14: the icon shape carries the state (colour is not enough on E-Ink); a problem also gets a badge.
@Composable
private fun SyncStatusButton(status: SyncStatus, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    val (icon, tint, description) = when (status) {
        SyncStatus.Checking -> Triple(Icons.Filled.Sync, cs.onSurfaceVariant, stringResource(R.string.cd_sync_checking))
        SyncStatus.NotRunning -> Triple(Icons.Filled.SyncDisabled, cs.error, stringResource(R.string.cd_sync_not_running))
        is SyncStatus.Alive -> Triple(Icons.Filled.Sync, cs.onSurfaceVariant, stringResource(R.string.cd_sync_alive))
        is SyncStatus.Idle -> Triple(Icons.Filled.CloudDone, if (isEink) cs.onSurface else cs.primary, stringResource(R.string.cd_sync_idle))
        is SyncStatus.Syncing -> Triple(Icons.Filled.Sync, cs.primary, stringResource(R.string.cd_sync_syncing))
        is SyncStatus.Problem -> Triple(Icons.Filled.SyncProblem, cs.error, stringResource(R.string.cd_sync_problem))
    }
    val alarm = status is SyncStatus.NotRunning || status is SyncStatus.Problem
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (alarm) Badge(containerColor = cs.error) }) {
            Icon(icon, contentDescription = description, tint = tint)
        }
    }
}

@Composable
private fun SyncDialog(status: SyncStatus, url: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val text = when (status) {
        SyncStatus.Checking -> stringResource(R.string.sync_dialog_checking)
        SyncStatus.NotRunning -> stringResource(R.string.sync_dialog_not_running, url)
        is SyncStatus.Alive -> stringResource(R.string.sync_dialog_alive, status.hint.asString())
        is SyncStatus.Idle -> stringResource(R.string.sync_dialog_idle, status.peersOnline, status.peersTotal)
        is SyncStatus.Syncing -> status.detail.asString()
        is SyncStatus.Problem -> status.text.asString()
    }
    ConfirmDialog(
        title = "Syncthing",
        body = text,
        confirmLabel = stringResource(R.string.sync_dialog_open),
        dismissLabel = stringResource(R.string.close),
        onDismiss = onDismiss,
        onConfirm = onOpen,
    )
}

@Composable
private fun EmberDot() {
    Box(
        Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(EmberBright, MaterialTheme.colorScheme.primary),
                ),
            ),
    )
}

// TASK-9: we show which folder is being scanned and give a way to change it (settings work without the permission).
@Composable
private fun PermissionPrompt(folderPath: String, onGrant: () -> Unit, onOpenSettings: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.permission_title),
            style = MaterialTheme.typography.titleLarge,
            color = cs.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .border(
                    if (LocalIsEink.current) 2.dp else 1.dp,
                    cs.outlineVariant,
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(folderPath, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onGrant) { Text(stringResource(R.string.permission_grant)) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onOpenSettings) {
            Text(stringResource(R.string.permission_change_folder), textDecoration = TextDecoration.Underline)
        }
    }
}

@Composable
private fun AppTile(
    app: AppEntry,
    freshBuilds: Set<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onInstall: (ApkBuild) -> Unit,
    onOpen: () -> Unit,
    onIgnore: () -> Unit,
    onDeleteFolder: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    // The last installed version (if any build is installed at all).
    val installedBuild = remember(app.builds, app.installedVersionCode) {
        app.installedVersionCode?.let { code -> app.builds.firstOrNull { it.versionCode == code } }
    }
    // Newer builds (versionCode > installed, or — when nothing is installed — all of them).
    val newerBuilds = app.newerBuilds
    val hasNewer = app.hasNewer
    val newest = app.builds.firstOrNull()
    // "Fresh" = newer builds we have never seen in a scan.
    val hasFresh = remember(newerBuilds, freshBuilds) {
        newerBuilds.any { SeenBuilds.key(app.folderName, it.versionCode) in freshBuilds }
    }
    val highlight = hasNewer

    val borderColor = if (highlight) cs.primary else cs.outlineVariant
    val borderWidth = if (highlight || isEink) 2.dp else 1.dp

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .border(borderWidth, borderColor, RoundedCornerShape(if (isEink) 4.dp else 14.dp)),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(if (isEink) 4.dp else 14.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                        )
                        if (hasFresh) {
                            Spacer(Modifier.width(6.dp))
                            NewDot()
                        }
                    }
                    // TASK-10/16: under the name stands what is on the device now (for an up-to-date app — version and date).
                    Text(
                        when {
                            hasNewer -> when {
                                installedBuild != null -> stringResource(R.string.tile_have, formatVersion(installedBuild))
                                app.installedVersionCode != null ->
                                    stringResource(R.string.tile_have_code, app.installedVersionCode)
                                else -> stringResource(R.string.tile_not_installed)
                            }
                            installedBuild != null ->
                                "${formatVersion(installedBuild)} · ${formatRelativeDate(LocalContext.current, installedBuild.modifiedAt)}"
                            else -> stringResource(R.string.tile_installed)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (hasNewer && newest != null) {
                    Spacer(Modifier.width(8.dp))
                    // Our own Button intercepts the tap, so it does not expand the tile.
                    Button(
                        onClick = { onInstall(newest) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(if (isEink) 4.dp else 12.dp),
                    ) {
                        Text(stringResource(R.string.install_version, newest.versionName), style = MaterialTheme.typography.labelLarge)
                    }
                } else if (app.canOpen) {
                    Spacer(Modifier.width(8.dp))
                    // Like "Install": its own button does not expand the tile.
                    OutlinedButton(
                        onClick = onOpen,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(if (isEink) 4.dp else 12.dp),
                        border = BorderStroke(if (isEink) 2.dp else 1.dp, cs.primary),
                    ) {
                        Text(stringResource(R.string.open), style = MaterialTheme.typography.labelLarge)
                    }
                }

                // TASK-20: ⋮ always at the tile's right edge and vertically centred, regardless of the button width.
                // Our own button intercepts the tap, so it does not expand the tile.
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_actions),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_ignore)) },
                            leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                            onClick = { menuOpen = false; onIgnore() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_delete_folder), color = cs.error) },
                            leadingIcon = {
                                Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = cs.error)
                            },
                            onClick = { menuOpen = false; confirmDelete = true },
                        )
                    }
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(top = 12.dp)) {
                    // AC5: packageName aligned with the label above: 48dp icon + 14dp Spacer = 62dp from the Card's left edge.
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(start = 62.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Divider()
                    Spacer(Modifier.height(4.dp))
                    BuildHistory(app = app, onInstall = onInstall)
                    // For an up-to-date app "Open" is already in the row; here only when "Install" stands there.
                    if (hasNewer && app.canOpen) {
                        Spacer(Modifier.height(8.dp))
                        Divider()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.End,
                        ) { TextButton(onClick = onOpen) { Text(stringResource(R.string.open)) } }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        // TASK-8: the dialog says which folder and how many files will disappear. Confirmation stays (invariant: irreversible).
        val shown = app.builds.take(5).joinToString("\n") { "• ${formatVersion(it)}" }
        val more = (app.builds.size - 5).takeIf { it > 0 }?.let { "\n" + stringResource(R.string.delete_more, it) }.orEmpty()
        ConfirmDialog(
            title = stringResource(R.string.delete_title, app.folderName),
            body = stringResource(R.string.delete_body, app.builds.size, shown + more),
            confirmLabel = pluralStringOf(R.plurals.delete_files, app.builds.size),
            destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; onDeleteFolder() },
        )
    }
}

// TASK-11: visible: the newest, the installed one and every one newer than installed; older ones under "Older versions".
@Composable
private fun BuildHistory(app: AppEntry, onInstall: (ApkBuild) -> Unit) {
    var showOlder by rememberSaveable(app.folderName) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val installed = app.installedVersionCode
    val indexed = app.builds.withIndex().toList()
    val (visible, older) = indexed.partition { (i, b) ->
        i == 0 || installed == null || b.versionCode >= installed
    }
    visible.forEach { (i, build) -> BuildRow(app, build, i, onInstall) }
    if (older.isNotEmpty()) {
        Text(
            stringResource(R.string.older_versions, older.size, if (showOlder) "▴" else "▾"),
            style = MaterialTheme.typography.labelLarge,
            color = cs.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showOlder = !showOlder }
                .padding(start = 13.dp, top = 10.dp, bottom = 10.dp),
        )
        if (showOlder) older.forEach { (i, build) -> BuildRow(app, build, i, onInstall) }
    }
}

@Composable
private fun BuildRow(app: AppEntry, build: ApkBuild, index: Int, onInstall: (ApkBuild) -> Unit) {
    val installed = app.installedVersionCode
    BuildRow(
        build = build,
        latest = index == 0,
        newer = installed == null || build.versionCode > installed,
        onClick = { onInstall(build) },
    )
}

@Composable
private fun NewDot() {
    Box(
        Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
    )
}

// TASK-20: a row of the "Not tracked" section: quieter than a tile, with "Track" (and "Open" when the app is installed).
@Composable
private fun IgnoredTile(app: AppEntry, onOpen: () -> Unit, onTrack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    val installed = app.builds.firstOrNull { it.versionCode == app.installedVersionCode }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (isEink) 2.dp else 1.dp, cs.outlineVariant, RoundedCornerShape(if (isEink) 4.dp else 14.dp)),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(if (isEink) 4.dp else 14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    installed?.let { formatVersion(it) } ?: stringResource(R.string.tile_not_installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            if (app.canOpen) TextButton(onClick = onOpen) { Text(stringResource(R.string.open)) }
            OutlinedButton(
                onClick = onTrack,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(if (isEink) 4.dp else 12.dp),
                border = BorderStroke(if (isEink) 2.dp else 1.dp, cs.primary),
            ) { Text(stringResource(R.string.track), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

// TASK-20: question after "Stop tracking", when Syncthing is reachable and there is an API key: add a pattern to this device's ignores?
@Composable
private fun PauseDownloadsDialog(app: AppEntry, onJustIgnore: () -> Unit, onPause: () -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        title = { Text(stringResource(R.string.pause_title), style = MaterialTheme.typography.titleLarge, color = cs.onSurface) },
        text = {
            Text(
                stringResource(R.string.pause_body, app.folderName),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        },
        confirmButton = { TextButton(onClick = onPause) { Text(stringResource(R.string.pause_confirm), color = cs.primary) } },
        dismissButton = { TextButton(onClick = onJustIgnore) { Text(stringResource(R.string.pause_just_ignore)) } },
    )
}

// Plurals from resources: Polish needs separate forms for 1, 2–4 and 5+ (except 12–14).
@Composable
private fun pluralStringOf(@androidx.annotation.PluralsRes id: Int, count: Int): String =
    LocalContext.current.resources.getQuantityString(id, count, count)

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String = stringResource(R.string.cancel),
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = cs.onSurface) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) cs.error else cs.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

@Composable
private fun Divider() {
    val isEink = LocalIsEink.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                if (isEink) MaterialTheme.colorScheme.outline
                else Color.Transparent,
            )
            .then(
                if (isEink) Modifier
                else Modifier.background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.outlineVariant,
                            Color.Transparent,
                        ),
                    ),
                ),
            ),
    )
}

@Composable
private fun AppIcon(app: AppEntry, size: Dp = 48.dp) {
    val bmp = app.icon
    if (bmp != null) {
        androidx.compose.foundation.Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = app.label,
            modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                app.label.take(1).uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// TASK-21: dates are formatted by the system (DateUtils) per the device language and its 12/24 h setting.
private const val DATE_TIME_FLAGS =
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME

private const val SHORT_DATE_FLAGS =
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH

private const val TIME_FLAGS = DateUtils.FORMAT_SHOW_TIME

private fun formatDate(context: Context, instant: Instant): String =
    DateUtils.formatDateTime(context, instant.toEpochMilli(), DATE_TIME_FLAGS)

// TASK-7: version as "1.37 (137)" — version name and build code separated, one place for formatting.
private fun formatVersion(build: ApkBuild): String = "${build.versionName} (${build.versionCode})"

// A date in a short, human form: "just now", "N min ago", "today HH:mm",
// "yesterday HH:mm", "N days ago", and finally a full date without time (in the device language).
private fun formatRelativeDate(context: Context, instant: Instant, now: Instant = Instant.now()): String {
    val zone = ZoneId.systemDefault()
    val minutes = ChronoUnit.MINUTES.between(instant, now)
    if (minutes < 1) return context.getString(R.string.date_just_now)
    if (minutes < 60) return context.getString(R.string.date_minutes_ago, minutes)

    val today = LocalDate.now(zone)
    val then = instant.atZone(zone).toLocalDate()
    val time = DateUtils.formatDateTime(context, instant.toEpochMilli(), TIME_FLAGS)
    return when (val days = ChronoUnit.DAYS.between(then, today)) {
        0L -> context.getString(R.string.date_today, time)
        1L -> context.getString(R.string.date_yesterday, time)
        in 2L..6L -> context.resources.getQuantityString(R.plurals.date_days_ago, days.toInt(), days.toInt())
        else -> DateUtils.formatDateTime(context, instant.toEpochMilli(), SHORT_DATE_FLAGS)
    }
}

@Composable
private fun BuildRow(build: ApkBuild, latest: Boolean, newer: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val date = remember(build.modifiedAt) { formatDate(context, build.modifiedAt) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The "fresh from the oven" marker only on the newest build that is newer than the installed one.
        Box(
            Modifier
                .size(width = 3.dp, height = 28.dp)
                .background(
                    if (latest && newer && !build.isInstalled) cs.primary else Color.Transparent,
                    RoundedCornerShape(2.dp),
                ),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                formatVersion(build),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = cs.onSurface,
            )
            Text(
                date,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        if (build.isInstalled) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = stringOf(R.string.installed),
                tint = if (LocalIsEink.current) cs.onSurface else CrustGold,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(24.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = stringOf(R.string.install),
                tint = cs.primary,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(24.dp),
            )
        }
    }
}

@Composable
private fun EmptyMessage(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "—",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun stringOf(resId: Int): String =
    androidx.compose.ui.res.stringResource(resId)
