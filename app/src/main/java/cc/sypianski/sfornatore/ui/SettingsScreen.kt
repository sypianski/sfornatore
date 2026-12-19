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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
    onUnignore: (String) -> Unit,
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
                            "ustawienia",
                            style = MaterialTheme.typography.displayMedium,
                            color = cs.onBackground,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "wróć",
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
                item {
                    IgnoredHeader(count = state.ignoredPackages.size)
                }
                if (state.ignoredPackages.isEmpty()) {
                    item {
                        Text(
                            "Brak ignorowanych pakietów.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    items(state.ignoredPackages.toList().sorted()) { pkg ->
                        IgnoredRow(
                            packageName = pkg,
                            label = labelFor(pkg, state.allApps),
                            onUnignore = { onUnignore(pkg) },
                        )
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

private fun labelFor(pkg: String, apps: List<AppEntry>): String? =
    apps.firstOrNull { it.packageName == pkg }?.label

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

// TASK-18: folder się wybiera, nie wpisuje; bez dostępu do plików nie ma czego przeglądać.
@Composable
private fun FolderSection(
    current: String,
    hasPermission: Boolean,
    onPick: () -> Unit,
    onGrantPermission: () -> Unit,
) {
    SectionCard {
        Text("Folder z APK-ami", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(current, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            if (hasPermission) {
                TextButton(onClick = onPick) { Text("Wybierz folder") }
            } else {
                TextButton(onClick = onGrantPermission) { Text("Przyznaj dostęp do plików") }
            }
        }
    }
}

// TASK-14: bez klucza API wiemy tylko, czy Syncthing żyje; z kluczem — też, czy folder jest zsynchronizowany.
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
            "Klucz API: web GUI Syncthinga → Akcje → Ustawienia → zakładka Ogólne (General). Bez niego ikona w pasku pokaże tylko, czy Syncthing działa. " +
                "Na tym urządzeniu łączymy się przez https i przypinamy certyfikat GUI; zdalny Syncthing musi mieć certyfikat zaufany przez system. Po http (adres z http://) tylko na Twoje wyraźne życzenie.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            label = { Text("Adres GUI") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = keyText,
            onValueChange = { keyText = it },
            label = { Text("Klucz API") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onResetPin) { Text("Zaufaj certyfikatowi od nowa") }
            TextButton(
                onClick = { onSave(urlText, keyText) },
                enabled = urlText != url || keyText != apiKey,
            ) { Text("Zapisz") }
        }
    }
}

@Composable
private fun ThemeSection(current: ThemeMode, onChange: (ThemeMode) -> Unit, isEink: Boolean) {
    SectionCard {
        Text("Wygląd", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Tryb E-Ink: tylko czerń i biel, bez cieni i gradientów.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("tryb E-Ink", modifier = Modifier.weight(1f))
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
    // Lokalny slajd, żeby DataStore nie był zalewany w trakcie przesuwania palcem.
    var value by remember(current) { mutableFloatStateOf(current) }
    SectionCard {
        Text("Rozmiar czcionki", style = MaterialTheme.typography.titleMedium)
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
            Text("mniejsza", style = MaterialTheme.typography.bodySmall)
            Text("większa", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun IgnoredHeader(count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Ignorowane pakiety",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (count > 0) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IgnoredRow(packageName: String, label: String?, onUnignore: () -> Unit) {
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
            .clickable { onUnignore() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label ?: packageName,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
            )
            if (label != null) {
                Text(
                    packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.Filled.Close,
            contentDescription = "odignoruj",
            tint = cs.onSurfaceVariant,
        )
    }
}
