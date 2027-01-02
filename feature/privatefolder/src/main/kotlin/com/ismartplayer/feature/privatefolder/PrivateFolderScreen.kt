package com.ismartplayer.feature.privatefolder

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.core.security.BiometricAuthManager
import com.ismartplayer.core.security.PinManager
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PrivateMediaItem
import com.ismartplayer.domain.repository.PrivateFolderRepository
import com.ismartplayer.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PrivateFolderViewModel @Inject constructor(
    private val repo: PrivateFolderRepository,
    private val settingsRepository: SettingsRepository,
    val biometricAuthManager: BiometricAuthManager
) : ViewModel() {

    val items: StateFlow<List<PrivateMediaItem>> = repo.observePrivateMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isUnlocked = MutableStateFlow(false)
    val isPinConfigured = MutableStateFlow(repo.isPinConfigured())
    val isKeyHealthy = MutableStateFlow(repo.isKeyHealthy())
    val biometricEnabled = MutableStateFlow(true)
    val isBusy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val authError = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            biometricEnabled.value = settingsRepository.preferences.first().biometricLockEnabled
        }
    }

    fun lock() { isUnlocked.value = false }
    fun clearMessage() { message.value = null }

    fun setupPin(pin: String, confirm: String) {
        if (!PinManager.isValidPinFormat(pin)) {
            authError.value = "PIN must be 4 to 8 digits"
            return
        }
        if (pin != confirm) {
            authError.value = "PINs do not match"
            return
        }
        if (repo.setPin(pin)) {
            isPinConfigured.value = true
            isUnlocked.value = true
            authError.value = null
            message.value = "Private Folder PIN configured with PBKDF2-SHA256"
        }
    }

    fun unlockWithPin(pin: String) {
        when (val code = repo.verifyPin(pin)) {
            0 -> { isUnlocked.value = true; authError.value = null }
            -1 -> authError.value = "PIN not configured"
            in Int.MIN_VALUE..-2 -> authError.value = "Too many attempts. Locked for ${(-code) / 1000}s."
            else -> authError.value = "Incorrect PIN ($code attempt(s) remaining)"
        }
    }

    fun markBiometricUnlocked() {
        isUnlocked.value = true
        authError.value = null
    }

    fun changePin(current: String, next: String) {
        if (!PinManager.isValidPinFormat(next)) {
            message.value = "New PIN must be 4 to 8 digits"
            return
        }
        message.value = if (repo.changePin(current, next)) "PIN updated" else "Current PIN is incorrect"
    }

    fun importVideo(uriString: String) {
        viewModelScope.launch {
            isBusy.value = true
            when (val res = repo.importIntoVault(uriString, null, MediaType.VIDEO)) {
                is AppResult.Success -> message.value = "Encrypted ${res.data.originalName} with AES-256-GCM"
                is AppResult.Error -> message.value = res.message
            }
            isBusy.value = false
        }
    }

    fun restore(item: PrivateMediaItem) {
        viewModelScope.launch {
            isBusy.value = true
            when (val res = repo.restoreFromVault(item.id)) {
                is AppResult.Success -> message.value = "Restored ${item.originalName} to Movies"
                is AppResult.Error -> message.value = res.message
            }
            isBusy.value = false
        }
    }

    fun delete(item: PrivateMediaItem) {
        viewModelScope.launch {
            when (val res = repo.deleteFromVault(item.id)) {
                is AppResult.Success -> message.value = "Securely deleted ${item.originalName}"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun recoverKeyInvalidation() {
        repo.resetVaultAfterKeyInvalidation()
        isKeyHealthy.value = true
        isPinConfigured.value = false
        isUnlocked.value = false
        message.value = "Keystore key regenerated. Set a new PIN."
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateFolderScreen(
    onBack: () -> Unit,
    onPlayVaultMedia: (PlayableItem) -> Unit,
    viewModel: PrivateFolderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val items by viewModel.items.collectAsStateWithLifecycle()
    val unlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val pinConfigured by viewModel.isPinConfigured.collectAsStateWithLifecycle()
    val keyHealthy by viewModel.isKeyHealthy.collectAsStateWithLifecycle()
    val biometricEnabled by viewModel.biometricEnabled.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var showChangePin by remember { mutableStateOf(false) }
    var pendingDeleteItem by remember { mutableStateOf<com.ismartplayer.domain.model.PrivateMediaItem?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importVideo(uri.toString())
    }

    // Lock automatically when leaving the Private Folder screen
    DisposableEffect(Unit) {
        onDispose { viewModel.lock() }
    }

    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Private Folder (AES-256-GCM)") },
                actions = {
                    if (unlocked) {
                        IconButton({ showChangePin = true }) { Icon(Icons.Rounded.Key, "Change PIN") }
                        IconButton({ viewModel.lock() }) { Icon(Icons.Rounded.Lock, "Lock vault") }
                    }
                }
            )
        },
        floatingActionButton = {
            if (unlocked) {
                FloatingActionButton(onClick = { picker.launch(arrayOf("video/*")) }) {
                    Icon(Icons.Rounded.Add, "Import encrypted video")
                }
            }
        }
    ) { padding ->
        when {
            !keyHealthy -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text("Keystore Key Invalidated", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android Keystore invalidated the vault encryption key (for example after a device lock-screen reset). Existing encrypted blobs cannot be decrypted without the original key. Reset the vault to generate a new key safely.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = viewModel::recoverKeyInvalidation) { Text("Reset Vault & Generate New Key") }
            }

            !unlocked -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text(if (pinConfigured) "Unlock Private Folder" else "Create Private Vault PIN", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Files are encrypted chunk-by-chunk using hardware-backed AES-256-GCM and streamed directly in memory during playback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("4–8 Digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!pinConfigured) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPinInput = it },
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                authError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (pinConfigured) viewModel.unlockWithPin(pinInput) else viewModel.setupPin(pinInput, confirmPinInput)
                        pinInput = ""
                        confirmPinInput = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (pinConfigured) "Unlock" else "Set PIN & Enter") }

                if (pinConfigured && biometricEnabled && activity != null && viewModel.biometricAuthManager.canAuthenticate()) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.biometricAuthManager.authenticate(
                                activity = activity,
                                title = "Unlock Private Folder",
                                subtitle = "Authenticate to access AES-256-GCM encrypted media",
                                onSuccess = viewModel::markBiometricUnlocked,
                                onError = { err -> viewModel.authError.value = err }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Fingerprint, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Use Biometrics")
                    }
                }
                }
            }

            else -> Column(Modifier.fillMaxSize().padding(padding)) {
                if (isBusy) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Processing AES-256-GCM vault file…")
                    }
                }
                if (items.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Lock,
                        title = "Vault is empty",
                        subtitle = "Tap + to encrypt videos into your private AES-256-GCM vault.",
                        actionLabel = "Import Video",
                        onActionClick = { picker.launch(arrayOf("video/*")) }
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(items, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onPlayVaultMedia(
                                        PlayableItem(
                                            id = item.id,
                                            uri = item.vaultPlaybackUri,
                                            title = item.originalName,
                                            subtitle = "Encrypted Vault",
                                            durationMs = item.durationMs,
                                            mediaType = item.mediaType,
                                            mimeType = item.mimeType
                                        )
                                    )
                                }
                            ) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.VideoLibrary, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${Formatters.formatDuration(item.durationMs)} • ${Formatters.formatFileSize(item.originalSizeBytes)} • Encrypted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton({ viewModel.restore(item) }) { Icon(Icons.Rounded.Restore, "Restore to gallery") }
                                    IconButton({ pendingDeleteItem = item }) { Icon(Icons.Rounded.Delete, "Secure delete", tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteItem?.let { target ->
        com.ismartplayer.core.designsystem.components.ConfirmDeleteDialog(
            title = "Delete from Private Folder?",
            message = "Are you sure you want to permanently delete \"${target.originalName}\" from the encrypted vault? This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.delete(target)
                pendingDeleteItem = null
            },
            onDismiss = { pendingDeleteItem = null }
        )
    }

    if (showChangePin) {
        var oldPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePin = false },
            title = { Text("Change Vault PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(oldPin, { if (it.length <= 8 && it.all(Char::isDigit)) oldPin = it }, label = { Text("Current PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                    OutlinedTextField(newPin, { if (it.length <= 8 && it.all(Char::isDigit)) newPin = it }, label = { Text("New PIN (4–8 digits)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.changePin(oldPin, newPin); showChangePin = false }) { Text("Update") }
            },
            dismissButton = { TextButton({ showChangePin = false }) { Text("Cancel") } }
        )
    }
}
