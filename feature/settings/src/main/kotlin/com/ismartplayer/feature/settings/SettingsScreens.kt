package com.ismartplayer.feature.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ismartplayer.core.asr.AsrCatalogState
import com.ismartplayer.core.asr.AsrPackStatus
import com.ismartplayer.core.asr.TinyAsrConstants
import com.ismartplayer.core.asr.TinyAsrFormatters
import com.ismartplayer.core.asr.TinyAsrModelManager
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.DecoderCapabilityInspector
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.core.designsystem.components.ThemeGalleryPicker
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val mediaRepository: MediaRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val subtitleDownloadRepository: SubtitleDownloadRepository,
    val tinyAsrModelManager: TinyAsrModelManager
) : ViewModel() {

    val prefs: StateFlow<SmartPlayerPreferences> = settingsRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmartPlayerPreferences())

    val excludedFolders: StateFlow<List<String>> = mediaRepository.observeExcludedFolderPaths()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val asrCatalog: StateFlow<AsrCatalogState> = tinyAsrModelManager.catalogState

    val message = MutableStateFlow<String?>(null)

    fun update(transform: (SmartPlayerPreferences) -> SmartPlayerPreferences) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun clearMessage() { message.value = null }

    fun refreshAsrCatalog() {
        viewModelScope.launch {
            tinyAsrModelManager.refreshManifest()
                .onSuccess { message.value = "TinyASR language catalog refreshed" }
                .onFailure { message.value = "Catalog refresh failed: ${it.message}" }
        }
    }

    fun downloadAsrPack(packId: String) {
        viewModelScope.launch {
            tinyAsrModelManager.downloadPack(packId)
                .onSuccess { message.value = "Downloaded $packId" }
                .onFailure { message.value = "Download failed: ${it.message}" }
        }
    }

    fun deleteAsrPack(packId: String) {
        viewModelScope.launch {
            tinyAsrModelManager.deletePack(packId)
                .onSuccess { message.value = "Removed $packId" }
                .onFailure { message.value = "Delete failed: ${it.message}" }
        }
    }

    fun unloadAsrModel() {
        tinyAsrModelManager.releaseLoadedModels()
        message.value = "Unloaded TinyASR model from memory"
    }

    fun rescan() {
        viewModelScope.launch {
            mediaRepository.scanDeviceMedia(prefs.value.showHiddenFolders)
            message.value = "Media library rescanned"
        }
    }

    fun includeFolder(path: String) {
        viewModelScope.launch {
            mediaRepository.includeFolder(path)
            val res = mediaRepository.scanDeviceMedia(prefs.value.showHiddenFolders)
            val name = com.ismartplayer.domain.model.FolderHierarchy.displayName(path)
            message.value = when (res) {
                is com.ismartplayer.core.common.result.AppResult.Success ->
                    "Restored \"$name\" (${res.data.folderCount} folders)"
                is com.ismartplayer.core.common.result.AppResult.Error ->
                    "Restored \"$name\", rescan failed: ${res.message}"
            }
        }
    }

    fun clearCache() {
        runCatching { context.cacheDir.deleteRecursively(); context.cacheDir.mkdirs() }
        message.value = "Temporary subtitle & thumbnail cache cleared"
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryStateRepository.clearHistory()
            message.value = "History cleared"
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            settingsRepository.resetAll()
            message.value = "All settings restored to defaults"
        }
    }

    fun saveOpenSubtitlesApiKey(key: String) {
        subtitleDownloadRepository.saveApiKey(key)
        message.value = if (key.isBlank()) "API key removed" else "OpenSubtitles API key saved encrypted"
    }

    fun maskedApiKey(): String = subtitleDownloadRepository.getMaskedApiKey()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenEqualizer: () -> Unit,
    onOpenSubtitleSettings: () -> Unit,
    onOpenPrivateFolder: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val excluded by viewModel.excludedFolders.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // PLAYER
            item { SettingsGroupTitle("Player") }
            item {
                SettingsCard {
                    SliderSetting("Default Speed", Formatters.formatSpeed(prefs.defaultSpeed), prefs.defaultSpeed, 0.25f..4f) {
                        viewModel.update { p -> p.copy(defaultSpeed = it) }
                    }
                    SliderSetting("Seek Interval", "${prefs.seekIntervalSeconds}s", prefs.seekIntervalSeconds.toFloat(), 3f..60f) {
                        viewModel.update { p -> p.copy(seekIntervalSeconds = it.toInt()) }
                    }
                    SliderSetting("Controls Timeout", "${prefs.controlsTimeoutMs / 1000f}s", prefs.controlsTimeoutMs.toFloat(), 1500f..15000f) {
                        viewModel.update { p -> p.copy(controlsTimeoutMs = it.toLong()) }
                    }
                    SwitchSetting("Auto-Resume Playback", "Restore last position on reopen", prefs.autoResume) {
                        viewModel.update { p -> p.copy(autoResume = it) }
                    }
                    Text("Default Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AspectRatioMode.entries) { mode ->
                            FilterChip(
                                selected = prefs.defaultAspectRatio == mode.name,
                                onClick = { viewModel.update { p -> p.copy(defaultAspectRatio = mode.name) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text("Default Orientation", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("AUTO", "LANDSCAPE", "PORTRAIT")) { ori ->
                            FilterChip(
                                selected = prefs.defaultOrientation == ori,
                                onClick = { viewModel.update { p -> p.copy(defaultOrientation = ori) } },
                                label = { Text(ori) }
                            )
                        }
                    }
                }
            }

            // GESTURES
            item { SettingsGroupTitle("Gestures") }
            item {
                SettingsCard {
                    SwitchSetting("Brightness Swipe (Left)", "Vertical swipe adjusts brightness", prefs.brightnessGestureEnabled) {
                        viewModel.update { p -> p.copy(brightnessGestureEnabled = it) }
                    }
                    SwitchSetting("Volume Swipe (Right)", "Vertical swipe adjusts volume", prefs.volumeGestureEnabled) {
                        viewModel.update { p -> p.copy(volumeGestureEnabled = it) }
                    }
                    SwitchSetting("Horizontal Seek Swipe", "Drag horizontally to seek", prefs.seekGestureEnabled) {
                        viewModel.update { p -> p.copy(seekGestureEnabled = it) }
                    }
                    SwitchSetting("Double-Tap Seek", "Rewind/forward left/right sides", prefs.doubleTapSeekEnabled) {
                        viewModel.update { p -> p.copy(doubleTapSeekEnabled = it) }
                    }
                    SwitchSetting("Double-Tap Center Play/Pause", "Tap center twice to toggle playback", prefs.doubleTapCenterPlayPause) {
                        viewModel.update { p -> p.copy(doubleTapCenterPlayPause = it) }
                    }
                    SwitchSetting("Pinch to Zoom & Pan", "Zoom up to 4x during playback", prefs.pinchZoomEnabled) {
                        viewModel.update { p -> p.copy(pinchZoomEnabled = it) }
                    }
                    SwitchSetting("Long-Press Speed Boost", "Hold to play at ${Formatters.formatSpeed(prefs.tempSpeedBoost)}", prefs.longPressSpeedEnabled) {
                        viewModel.update { p -> p.copy(longPressSpeedEnabled = it) }
                    }
                    SwitchSetting("Swipe Down to Minimize", "Enter PiP by swiping down center", prefs.swipeDownMinimizeEnabled) {
                        viewModel.update { p -> p.copy(swipeDownMinimizeEnabled = it) }
                    }
                    SliderSetting("Gesture Sensitivity", "${"%.1f".format(prefs.gestureSensitivity)}×", prefs.gestureSensitivity, 0.5f..2.0f) {
                        viewModel.update { p -> p.copy(gestureSensitivity = it) }
                    }
                }
            }

            // AUDIO
            item { SettingsGroupTitle("Audio") }
            item {
                SettingsCard {
                    LinkRow("Equalizer & Bass Boost", "5/10-band EQ, presets & virtualizer", Icons.Rounded.Equalizer, onOpenEqualizer)
                    SwitchSetting("Background Playback", "Continue playing audio when app minimizes", prefs.backgroundPlaybackEnabled) {
                        viewModel.update { p -> p.copy(backgroundPlaybackEnabled = it) }
                    }
                    SwitchSetting("Mono Audio Downmix", "Combine stereo channels to mono", prefs.monoAudioEnabled) {
                        viewModel.update { p -> p.copy(monoAudioEnabled = it) }
                    }
                }
            }

            // SUBTITLES
            item { SettingsGroupTitle("Subtitles") }
            item {
                SettingsCard {
                    LinkRow("Subtitle Settings & Online Downloads", "Font, color, TinyASR AI packs, OpenSubtitles API key", Icons.Rounded.Subtitles, onOpenSubtitleSettings)
                }
            }

            // LIBRARY
            item { SettingsGroupTitle("Library") }
            item {
                SettingsCard {
                    SwitchSetting("Show Hidden Folders", "Include dot-prefixed folders in scans", prefs.showHiddenFolders) {
                        viewModel.update { p -> p.copy(showHiddenFolders = it) }
                    }
                    SwitchSetting("Auto-Generate Thumbnails", "Use platform thumbnail APIs", prefs.autoGenerateThumbnails) {
                        viewModel.update { p -> p.copy(autoGenerateThumbnails = it) }
                    }
                    if (excluded.isNotEmpty()) {
                        Text("Excluded Folders (tap to restore)", style = MaterialTheme.typography.labelLarge)
                        excluded.forEach { path ->
                            TextButton(onClick = { viewModel.includeFolder(path) }) { Text("Restore: $path") }
                        }
                    }
                    Button(onClick = viewModel::rescan, modifier = Modifier.fillMaxWidth()) { Text("Rescan Media Library") }
                }
            }

            // APPEARANCE
            item { SettingsGroupTitle("Appearance") }
            item {
                SettingsCard {
                    ThemeGalleryPicker(
                        selectedModeName = prefs.themeMode,
                        selectedAccentName = prefs.accentPalette,
                        dynamicColorsEnabled = prefs.dynamicColorsEnabled,
                        onSelectMode = { mode -> viewModel.update { p -> p.copy(themeMode = mode.name) } },
                        onSelectAccent = { pal -> viewModel.update { p -> p.copy(accentPalette = pal.name) } },
                        onSelectModeAndAccent = { mode, pal ->
                            viewModel.update { p -> p.copy(themeMode = mode.name, accentPalette = pal.name, dynamicColorsEnabled = false) }
                        },
                        selectedEffectsLevel = prefs.themeEffectsLevel,
                        onSelectEffectsLevel = { lvl -> viewModel.update { p -> p.copy(themeEffectsLevel = lvl) } },
                        onToggleDynamicColors = { enabled -> viewModel.update { p -> p.copy(dynamicColorsEnabled = enabled) } }
                    )
                }
            }

            // PRIVACY
            item { SettingsGroupTitle("Privacy & Security") }
            item {
                SettingsCard {
                    LinkRow("Private Folder", "AES-256-GCM encrypted media vault", Icons.Rounded.Lock, onOpenPrivateFolder)
                    SwitchSetting("Biometric Unlock", "Allow fingerprint/face unlock for vault", prefs.biometricLockEnabled) {
                        viewModel.update { p -> p.copy(biometricLockEnabled = it) }
                    }
                    SwitchSetting("Incognito Playback", "Pause saving watch history & resume progress", prefs.incognitoHistoryEnabled) {
                        viewModel.update { p -> p.copy(incognitoHistoryEnabled = it) }
                    }
                    OutlinedButton(onClick = viewModel::clearHistory, modifier = Modifier.fillMaxWidth()) { Text("Clear Watch History") }
                }
            }

            // ADVANCED
            item { SettingsGroupTitle("Advanced & Diagnostics") }
            item {
                SettingsCard {
                    SwitchSetting("Hardware Decoding Priority", "Prefer MediaCodec hardware decoders", prefs.hardwareDecodingEnabled) {
                        viewModel.update { p -> p.copy(hardwareDecodingEnabled = it) }
                    }
                    SwitchSetting("Decoder Fallback", "Fall back to software decoder when available", prefs.decoderFallbackEnabled) {
                        viewModel.update { p -> p.copy(decoderFallbackEnabled = it) }
                    }
                    SwitchSetting("Show Playback Stats HUD", "Display codec, FPS, bitrate, dropped frames", prefs.showStatsOverlay) {
                        viewModel.update { p -> p.copy(showStatsOverlay = it) }
                    }
                    SliderSetting("Network Buffer", "${prefs.networkBufferMs / 1000}s", prefs.networkBufferMs.toFloat(), 3000f..60000f) {
                        viewModel.update { p -> p.copy(networkBufferMs = it.toInt()) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::clearCache, modifier = Modifier.weight(1f)) { Text("Clear Cache") }
                        OutlinedButton(onClick = { showResetConfirm = true }, modifier = Modifier.weight(1f)) { Text("Reset All") }
                    }
                    LinkRow("About iSmartPlayer & Diagnostics", "Privacy promise, decoder matrix, licenses", Icons.Rounded.Info, onOpenAbout)
                }
            }
            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset all settings?") },
            text = { Text("Preferences will return to factory defaults. Your media files, playlists, and Private Folder are not deleted.") },
            confirmButton = {
                TextButton(onClick = { viewModel.resetSettings(); showResetConfirm = false }) { Text("Reset") }
            },
            dismissButton = { TextButton({ showResetConfirm = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val asrCatalog by viewModel.asrCatalog.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var apiKey by remember { mutableStateOf("") }
    var defaultLang by remember { mutableStateOf(prefs.defaultSubtitleLanguage) }
    var showAllPacks by remember { mutableStateOf(false) }

    LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Subtitle Settings") }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SettingsCard {
                    OutlinedTextField(
                        value = defaultLang,
                        onValueChange = { defaultLang = it; viewModel.update { p -> p.copy(defaultSubtitleLanguage = it.trim()) } },
                        label = { Text("Default Language Code (en, hi, es…)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Font Family", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("SANS_SERIF", "SERIF", "MONOSPACE")) { f ->
                            FilterChip(prefs.subtitleFontFamily == f, { viewModel.update { p -> p.copy(subtitleFontFamily = f) } }, { Text(f) })
                        }
                    }
                    SliderSetting("Font Size", "${prefs.subtitleFontSizeSp.toInt()} sp", prefs.subtitleFontSizeSp, 10f..42f) {
                        viewModel.update { p -> p.copy(subtitleFontSizeSp = it) }
                    }
                    SliderSetting("Vertical Bottom Margin", "${(prefs.subtitleBottomPositionFraction * 100).toInt()}%", prefs.subtitleBottomPositionFraction, 0.02f..0.4f) {
                        viewModel.update { p -> p.copy(subtitleBottomPositionFraction = it) }
                    }
                    SwitchSetting("Auto-Detect External Subtitles", "Match .srt/.ass/.ssa/.vtt/.ttml files", prefs.subtitleAutoDetectExternal) {
                        viewModel.update { p -> p.copy(subtitleAutoDetectExternal = it) }
                    }
                    SwitchSetting("Text Outline", "High contrast border around glyphs", prefs.subtitleOutlineEnabled) {
                        viewModel.update { p -> p.copy(subtitleOutlineEnabled = it) }
                    }
                    SwitchSetting("Drop Shadow", "Subtle shadow behind subtitle text", prefs.subtitleShadowEnabled) {
                        viewModel.update { p -> p.copy(subtitleShadowEnabled = it) }
                    }
                    Text("Character Encoding", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("UTF-8", "UTF-16", "ISO-8859-1", "windows-1252", "windows-1256", "Shift_JIS", "GB18030")) { enc ->
                            FilterChip(prefs.subtitleEncoding == enc, { viewModel.update { p -> p.copy(subtitleEncoding = enc) } }, { Text(enc) })
                        }
                    }
                    Text("Text Color", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("White" to 0xFFFFFFFFL, "Yellow" to 0xFFFFEB3BL, "Cyan" to 0xFF22D3EEL, "Green" to 0xFF4ADE80L)) { (label, hex) ->
                            FilterChip(prefs.subtitleTextColor == hex, { viewModel.update { p -> p.copy(subtitleTextColor = hex) } }, { Text(label) })
                        }
                    }
                }
            }
            item {
                SettingsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Offline AI Captions (TinyASR)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (asrCatalog.nativeAvailable) {
                                    "Engine Ready (v${asrCatalog.libraryVersion}, arm64-v8a) • 100% on-device, zero API key"
                                } else {
                                    "Native library unavailable on this ABI (requires arm64-v8a device build)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (asrCatalog.nativeAvailable) Color(0xFF22C55E) else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (asrCatalog.totalDiskBytes > 0L) {
                        Text(
                            text = "Downloaded models: ${Formatters.formatFileSize(asrCatalog.totalDiskBytes)}" +
                                (asrCatalog.loadedPackName?.let { " • Active in RAM: $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Tip: Great for video dialogue & podcasts. For studio songs, keep LRCLIB primary — TinyASR lyrics are Beta because Silero VAD skips loud music.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (asrCatalog.installedLanguageCodes.isNotEmpty()) {
                        Text("Recognition Language", style = MaterialTheme.typography.labelLarge)
                        val langChoices = buildList {
                            if (asrCatalog.hasLidInstalled) add(TinyAsrConstants.AUTO_LANGUAGE)
                            addAll(asrCatalog.installedLanguageCodes)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(langChoices) { code ->
                                FilterChip(
                                    selected = prefs.asrLanguageSelection.equals(code, ignoreCase = true),
                                    onClick = { viewModel.update { p -> p.copy(asrLanguageSelection = code) } },
                                    label = { Text(TinyAsrFormatters.friendlyLanguageName(code)) }
                                )
                            }
                        }
                    }
                    Text("Accuracy / Speed", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.asrBeamWidth <= 1,
                            onClick = { viewModel.update { p -> p.copy(asrBeamWidth = 1) } },
                            label = { Text("Fast (Greedy)") }
                        )
                        FilterChip(
                            selected = prefs.asrBeamWidth > 1,
                            onClick = { viewModel.update { p -> p.copy(asrBeamWidth = 4) } },
                            label = { Text("Accurate (Beam 4)") }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = viewModel::refreshAsrCatalog,
                            enabled = !asrCatalog.isRefreshing,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (asrCatalog.isRefreshing) "Refreshing…" else "Refresh Catalog")
                        }
                        if (asrCatalog.loadedPackName != null) {
                            OutlinedButton(onClick = viewModel::unloadAsrModel) {
                                Text("Free RAM")
                            }
                        }
                    }
                    HorizontalDivider()
                    val visiblePacks = if (showAllPacks) asrCatalog.packs else asrCatalog.packs.take(10)
                    visiblePacks.forEach { pack ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(pack.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (pack.status == AsrPackStatus.INSTALLED) {
                                                "${pack.languageLabels} • ${Formatters.formatFileSize(pack.installedSizeBytes)}"
                                            } else {
                                                "${pack.languageLabels} • ${pack.approxSizeLabel}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    when (pack.status) {
                                        AsrPackStatus.INSTALLED -> TextButton(onClick = { viewModel.deleteAsrPack(pack.id) }) {
                                            Text("Delete", color = MaterialTheme.colorScheme.error)
                                        }
                                        AsrPackStatus.DOWNLOADING -> Text(
                                            "${(pack.downloadProgress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        else -> OutlinedButton(onClick = { viewModel.downloadAsrPack(pack.id) }) {
                                            Text(if (pack.status == AsrPackStatus.ERROR) "Retry" else "Download")
                                        }
                                    }
                                }
                                if (pack.status == AsrPackStatus.DOWNLOADING) {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { pack.downloadProgress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (pack.errorMessage != null) {
                                    Text(pack.errorMessage!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                    if (asrCatalog.packs.size > 10) {
                        TextButton(
                            onClick = { showAllPacks = !showAllPacks },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (showAllPacks) "Show fewer packs" else "Show all ${asrCatalog.packs.size} packs")
                        }
                    }
                }
            }
            item {
                SettingsCard {
                    Text("Online Subtitles (OpenSubtitles API Key)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Current: ${viewModel.maskedApiKey().ifBlank { "Not set" }}. Stored encrypted in Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "How to get a free key: sign in at opensubtitles.com → Profile → API Consumers → Create Consumer → copy the generated API Key (not your account password).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(apiKey, { apiKey = it }, label = { Text("Enter OpenSubtitles.com Consumer API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { viewModel.saveOpenSubtitlesApiKey(apiKey); apiKey = "" }, modifier = Modifier.weight(1f)) { Text("Save Key") }
                        if (viewModel.maskedApiKey().isNotBlank()) {
                            OutlinedButton(onClick = { viewModel.saveOpenSubtitlesApiKey(""); apiKey = "" }) { Text("Clear") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val codecs = remember { DecoderCapabilityInspector.inspect() }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("About iSmartPlayer") }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SettingsCard {
                    Text("iSmartPlayer v1.0.0", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("com.ismartplayer.video • 100% Free • Ad-Free • Offline-First", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Privacy Promise: Zero ads, zero subscriptions, zero tracking, zero analytics, zero cloud media uploads. Internet permission is used strictly when you initiate network streaming (HTTP/HLS/DASH/RTSP/SMB/WebDAV/FTP), subtitle downloads, or on-demand TinyASR language pack downloads.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Decoder & Licensing Note: Playback combines AndroidX Media3 (Apache 2.0), device MediaCodec hardware/software decoders, and NextLib Media3 FFmpeg extensions (nextlib-media3ext 1.9.3-0.12.0, GPL-3.0) bundling FFmpeg (LGPL-3.0-or-later) software fallback decoders (AAC, MP3/MP2/MP1, AC-3, E-AC-3, TrueHD, DTS/DTS-HD, Vorbis, Opus, FLAC, ALAC, AMR-NB/WB, PCM µ-law/A-law, H.264, H.265/HEVC, MPEG/MPEG-2, VP8, VP9). Other codecs (e.g. AV1, VC-1, WMA, DivX) depend on device MediaCodec support.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "On-Device AI Captions: Optional TinyASR engine & models by TelegramMessenger / dkaraush (Apache License 2.0, pinned commit ${TinyAsrConstants.PINNED_UPSTREAM_COMMIT.take(7)}), Silero VAD (MIT License), trained primarily on YODAS v3 (CC BY 3.0). Audio is processed 100% locally on-device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { Text("Hardware & Software Decoder Matrix", style = MaterialTheme.typography.titleMedium) }
            val ffmpegFallbackMimes = setOf(
                "audio/mp4a-latm", "audio/mpeg", "audio/ac3", "audio/eac3", "audio/eac3-joc",
                "audio/true-hd", "audio/vnd.dts", "audio/vorbis", "audio/opus",
                "audio/3gpp", "audio/amr-wb", "audio/flac", "audio/alac",
                "video/avc", "video/hevc", "video/mpeg2", "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9"
            )
            items(codecs) { c ->
                val hasFfmpegFallback = c.mimeType.lowercase() in ffmpegFallbackMimes
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = c.preferredDecoderName
                                    ?: if (hasFfmpegFallback) "NextLib FFmpeg software fallback" else "Unavailable on this device",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = when {
                                c.hasHardwareDecoder -> "HW"
                                c.hasSoftwareDecoder -> "SW"
                                hasFfmpegFallback -> "FFmpeg"
                                else -> "N/A"
                            },
                            color = when {
                                c.hasHardwareDecoder -> Color(0xFF22C55E)
                                c.hasSoftwareDecoder -> Color(0xFFF59E0B)
                                hasFfmpegFallback -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.error
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
}

@Composable
private fun SettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = themeGlassSurface(selected = false),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(selected = false)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun SwitchSetting(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderSetting(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
