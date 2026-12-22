package cc.sypianski.sfornatore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cc.sypianski.sfornatore.R
import cc.sypianski.sfornatore.data.AppEntry
import cc.sypianski.sfornatore.data.ThemeMode
import cc.sypianski.sfornatore.ui.theme.LocalIsEink

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: UiState,
    onBack: () -> Unit,
    onSetFolder: (String) -> Unit,
    onGrantPermission: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetFontScale: (Float) -> Unit,
    onSetSyncthing: (url: String, apiKey: String) -> Unit,
    onResetSyncthingPin: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    var pickingFolder by rememberSaveable { mutableStateOf(false) }
    if (pickingFolder) {
        FolderPicker(
            current = state.folderPath,
            onPick = {
                onSetFolder(it)
                pickingFolder = false
            },
            onClose = { pickingFolder = false },
        )
        return
    }
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Scaffold(
            containerColor = cs.background,
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = cs.background,
                        scrolledContainerColor = cs.background,
                    ),
                    title = {
                        Text(
                            stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.displayMedium,
                            color = cs.onBackground,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = cs.onSurfaceVariant,
                            )
                        }
                    },
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    FolderSection(
                        current = state.folderPath,
                        hasPermission = state.hasPermission,
                        onPick = { pickingFolder = true },
                        onGrantPermission = onGrantPermission,
                    )
                }
                item { SyncthingSection(state.syncthingUrl, state.syncthingApiKey, onSetSyncthing, onResetSyncthingPin) }
                item {
                    ThemeSection(
                        current = state.themeMode,
                        onChange = onSetTheme,
                        isEink = isEink,
                    )
                }
                item {
                    FontScaleSection(
                        current = state.fontScale,
                        onChange = onSetFontScale,
                    )
                }
                item { AboutSection() }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** Version from the installed app's manifest: "0.12.0 (19)". */
@Composable
private fun appVersionLabel(): String {
    val context = LocalContext.current
    return remember {
        runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION") info.versionCode.toLong()
            }
            "${info.versionName} ($code)"
        }.getOrDefault("")
    }
}

// TASK-21: where the name "Sfornatore" comes from and what version this is.
@Composable
private fun AboutSection() {
    SectionCard {
        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.about_name_origin),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.about_version, appVersionLabel()),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isEink = LocalIsEink.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (isEink) 2.dp else 1.dp,
                cs.outlineVariant,
                RoundedCornerShape(if (isEink) 4.dp else 14.dp),
            ),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(if (isEink) 4.dp else 14.dp),
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

// TASK-18: the folder is picked, not typed; without file access there is nothing to browse.
@Composable
private fun FolderSection(
    current: String,
    hasPermission: Boolean,
    onPick: () -> Unit,
    onGrantPermission: () -> Unit,
) {
    SectionCard {
        Text(stringResource(R.string.settings_folder_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(current, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            if (hasPermission) {
                TextButton(onClick = onPick) { Text(stringResource(R.string.settings_pick_folder)) }
            } else {
                TextButton(onClick = onGrantPermission) { Text(stringResource(R.string.settings_grant_files)) }
            }
        }
    }
}

// TASK-14: without an API key we only know whether Syncthing is alive; with a key — also whether the folder is synced.
@Composable
private fun SyncthingSection(
    url: String,
    apiKey: String,
    onSave: (String, String) -> Unit,
    onResetPin: () -> Unit,
) {
    var urlText by rememberSaveable(url) { mutableStateOf(url) }
    var keyText by rememberSaveable(apiKey) { mutableStateOf(apiKey) }
    SectionCard {
        Text("Syncthing", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.settings_syncthing_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            label = { Text(stringResource(R.string.settings_gui_address)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = keyText,
            onValueChange = { keyText = it },
            label = { Text(stringResource(R.string.settings_api_key)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onResetPin) { Text(stringResource(R.string.settings_trust_again)) }
            TextButton(
                onClick = { onSave(urlText, keyText) },
                enabled = urlText != url || keyText != apiKey,
            ) { Text(stringResource(R.string.settings_save)) }
        }
    }
}

@Composable
private fun ThemeSection(current: ThemeMode, onChange: (ThemeMode) -> Unit, isEink: Boolean) {
    SectionCard {
        Text(stringResource(R.string.settings_appearance), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.settings_eink_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_eink), modifier = Modifier.weight(1f))
            Switch(
                checked = current == ThemeMode.EINK,
                onCheckedChange = { on ->
                    onChange(if (on) ThemeMode.EINK else ThemeMode.COLOR)
                },
            )
        }
    }
}

@Composable
private fun FontScaleSection(current: Float, onChange: (Float) -> Unit) {
    // Local slider state so DataStore is not flooded while the finger drags.
    var value by remember(current) { mutableFloatStateOf(current) }
    SectionCard {
        Text(stringResource(R.string.settings_font_size), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "%.2f×".format(value),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onChange(value) },
            valueRange = 0.75f..1.75f,
            steps = 3, // 0.75 / 1.0 / 1.25 / 1.5 / 1.75
        )
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_smaller), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.settings_larger), style = MaterialTheme.typography.bodySmall)
        }
    }
}
