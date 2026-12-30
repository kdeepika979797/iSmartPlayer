package com.ismartplayer.core.designsystem.components

import android.app.Activity
import android.app.RecoverableSecurityException
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PendingMediaDelete(
    val uris: List<String>,
    val label: String
)

class MediaDeleteController internal constructor(
    private val onRequest: (List<String>, String) -> Unit,
    private val onRequestDirect: (List<String>) -> Unit
) {
    fun requestDelete(uri: String, label: String) {
        if (uri.isNotBlank()) onRequest(listOf(uri), label.ifBlank { "this file" })
    }

    fun requestDelete(uris: List<String>, label: String = "${uris.size} item(s)") {
        val clean = uris.filter { it.isNotBlank() }.distinct()
        if (clean.isNotEmpty()) onRequest(clean, label)
    }

    /**
     * Use ONLY when the caller already displayed an explicit "Are you sure you want to delete?"
     * confirmation dialog to avoid showing two stacked popups.
     */
    fun requestDeleteDirect(uri: String) {
        if (uri.isNotBlank()) onRequestDirect(listOf(uri))
    }
}

/**
 * Reusable confirmation popup dialog for deleting streams, subtitles, vault items, etc.
 */
@Composable
fun ConfirmDeleteDialog(
    title: String = "Are you sure you want to delete?",
    message: String,
    confirmLabel: String = "Delete",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Shows an "Are you sure you want to delete?" confirmation dialog first, then performs
 * Scoped-Storage-compliant deletion:
 * - Tries direct delete for app-owned files, `file://`, SAF documents, and pre-Android-10 media.
 * - On Android 11+ (API 30+), launches `MediaStore.createDeleteRequest` for any remaining items.
 * - On Android 10 (API 29), handles `RecoverableSecurityException` sequentially.
 */
@Composable
fun rememberMediaDeleteController(
    onComplete: (deletedUris: List<String>, cancelled: Boolean, errorMessage: String?) -> Unit
): MediaDeleteController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingConfirm by remember { mutableStateOf<PendingMediaDelete?>(null) }
    var alreadyDeleted by remember { mutableStateOf<List<String>>(emptyList()) }
    var consentUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var api29Remaining by remember { mutableStateOf<List<String>>(emptyList()) }
    var api29ActiveUri by remember { mutableStateOf<String?>(null) }
    var pendingApi29Request by remember { mutableStateOf<IntentSenderRequest?>(null) }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val currentBatch = consentUris
        val prevDeleted = alreadyDeleted
        if (result.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val merged = (prevDeleted + currentBatch).distinct()
                consentUris = emptyList()
                alreadyDeleted = emptyList()
                onComplete(merged, false, null)
            } else {
                // API 29: retry deleting the granted URI, then continue any remaining URIs
                val active = api29ActiveUri
                val rest = api29Remaining
                scope.launch {
                    val newlyDeleted = mutableListOf<String>()
                    if (active != null) {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { context.contentResolver.delete(Uri.parse(active), null, null) > 0 }
                                .getOrDefault(false)
                        }
                        if (ok) newlyDeleted += active
                    }
                    val nextAlready = (prevDeleted + newlyDeleted).distinct()
                    api29ActiveUri = null
                    if (rest.isEmpty()) {
                        consentUris = emptyList()
                        alreadyDeleted = emptyList()
                        onComplete(nextAlready, false, null)
                    } else {
                        val nextDeleted = mutableListOf<String>()
                        var nextConsentIntent: IntentSenderRequest? = null
                        var nextActive: String? = null
                        val nextRest = mutableListOf<String>()
                        withContext(Dispatchers.IO) {
                            for (i in rest.indices) {
                                val uStr = rest[i]
                                try {
                                    if (context.contentResolver.delete(Uri.parse(uStr), null, null) > 0) {
                                        nextDeleted += uStr
                                    }
                                } catch (e: SecurityException) {
                                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                                        nextActive = uStr
                                        nextConsentIntent = IntentSenderRequest.Builder(
                                            e.userAction.actionIntent.intentSender
                                        ).build()
                                        nextRest.addAll(rest.subList(i + 1, rest.size))
                                        break
                                    }
                                }
                            }
                        }
                        if (nextConsentIntent != null && nextActive != null) {
                            alreadyDeleted = (nextAlready + nextDeleted).distinct()
                            api29ActiveUri = nextActive
                            api29Remaining = nextRest
                            consentUris = listOf(nextActive!!) + nextRest
                            pendingApi29Request = nextConsentIntent
                        } else {
                            consentUris = emptyList()
                            alreadyDeleted = emptyList()
                            api29Remaining = emptyList()
                            onComplete((nextAlready + nextDeleted).distinct(), false, null)
                        }
                    }
                }
            }
        } else {
            consentUris = emptyList()
            alreadyDeleted = emptyList()
            api29ActiveUri = null
            api29Remaining = emptyList()
            onComplete(prevDeleted, true, "Delete cancelled")
        }
    }

    LaunchedEffect(pendingApi29Request) {
        pendingApi29Request?.let { req ->
            pendingApi29Request = null
            consentLauncher.launch(req)
        }
    }

    fun executeDelete(uris: List<String>) {
        scope.launch {
            val directDeleted = mutableListOf<String>()
            val needsConsent = mutableListOf<String>()
            var lastError: String? = null
            var api29IntentSender: android.content.IntentSender? = null
            var api29FirstUri: String? = null
            val api29Queue = mutableListOf<String>()

            withContext(Dispatchers.IO) {
                for (i in uris.indices) {
                    val raw = uris[i]
                    val uri = Uri.parse(raw)
                    try {
                        when {
                            raw.startsWith("content://") && uri.authority == MediaStore.AUTHORITY -> {
                                val rows = context.contentResolver.delete(uri, null, null)
                                if (rows > 0) directDeleted += raw else needsConsent += raw
                            }
                            raw.startsWith("content://") -> {
                                val doc = DocumentFile.fromSingleUri(context, uri)
                                val ok = (doc != null && doc.delete()) ||
                                    context.contentResolver.delete(uri, null, null) > 0
                                if (ok) directDeleted += raw else lastError = "Permission denied for document."
                            }
                            else -> {
                                val f = File(uri.path ?: raw)
                                if (!f.exists() || f.delete()) directDeleted += raw
                                else lastError = "Unable to delete ${f.name}."
                            }
                        }
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uri.authority == MediaStore.AUTHORITY) {
                            needsConsent += raw
                        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                            if (api29IntentSender == null) {
                                api29IntentSender = e.userAction.actionIntent.intentSender
                                api29FirstUri = raw
                            } else {
                                api29Queue += raw
                            }
                        } else {
                            lastError = e.message ?: "System denied deleting this file."
                        }
                    } catch (e: Exception) {
                        lastError = e.message ?: "Failed to delete file."
                    }
                }
            }

            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && needsConsent.isNotEmpty() -> {
                    val reqResult = runCatching {
                        val pi = MediaStore.createDeleteRequest(
                            context.contentResolver,
                            needsConsent.map { Uri.parse(it) }
                        )
                        alreadyDeleted = directDeleted
                        consentUris = needsConsent
                        consentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }
                    if (reqResult.isFailure) {
                        onComplete(
                            directDeleted,
                            false,
                            reqResult.exceptionOrNull()?.message ?: "Unable to request delete permission."
                        )
                    }
                }
                Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && api29IntentSender != null && api29FirstUri != null -> {
                    alreadyDeleted = directDeleted
                    api29ActiveUri = api29FirstUri
                    api29Remaining = api29Queue
                    consentUris = listOf(api29FirstUri!!) + api29Queue
                    consentLauncher.launch(IntentSenderRequest.Builder(api29IntentSender!!).build())
                }
                else -> {
                    val err = if (directDeleted.isEmpty() && lastError == null && needsConsent.isNotEmpty()) {
                        "System denied deleting this file."
                    } else {
                        lastError
                    }
                    onComplete(directDeleted, false, err)
                }
            }
        }
    }

    pendingConfirm?.let { target ->
        val desc = if (target.uris.size == 1) {
            "Are you sure you want to permanently delete \"${target.label}\" from your device? This action cannot be undone."
        } else {
            "Are you sure you want to permanently delete ${target.uris.size} selected item(s) from your device? This action cannot be undone."
        }
        ConfirmDeleteDialog(
            title = if (target.uris.size == 1) "Delete media?" else "Delete ${target.uris.size} items?",
            message = desc,
            confirmLabel = "Delete",
            onConfirm = {
                pendingConfirm = null
                executeDelete(target.uris)
            },
            onDismiss = { pendingConfirm = null }
        )
    }

    return remember {
        MediaDeleteController(
            onRequest = { uris, label -> pendingConfirm = PendingMediaDelete(uris, label) },
            onRequestDirect = { uris -> executeDelete(uris) }
        )
    }
}
