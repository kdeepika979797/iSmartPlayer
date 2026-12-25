package com.ismartplayer.feature.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.util.TypedValue
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.model.RepeatModeOption
import com.ismartplayer.playback.floating.FloatingPlayerService
import kotlinx.coroutines.delay
import kotlin.math.abs

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSubtitleSettings: () -> Unit,
    onOpenVideoInfo: (String) -> Unit,
    onOpenSleepTimer: () -> Unit,
    viewModel: VideoPlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    val state by viewModel.engineHolder.uiState.collectAsStateWithLifecycle()
    val player by viewModel.engineHolder.playerFlow.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val subSearch by viewModel.subtitleSearch.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isLandscapeLocked by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(prefs.showStatsOverlay) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Gesture visual states
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var brightnessOverlay by remember { mutableStateOf<Float?>(null) }
    var volumeOverlay by remember { mutableStateOf<Float?>(null) }
    var seekOverlayDelta by remember { mutableStateOf<Long?>(null) }
    var seekBasePosMs by remember { mutableLongStateOf(0L) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1f) }
    var doubleTapHint by remember { mutableStateOf<String?>(null) }
    var toastBadge by remember { mutableStateOf<String?>(null) }

    // Sheets & Dialogs
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSubtitleSearchDialog by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var subtitleQuery by remember { mutableStateOf("") }
    var subtitleLang by remember { mutableStateOf(prefs.defaultSubtitleLanguage) }
    var apiKeyDraft by remember { mutableStateOf("") }

    val subtitlePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.engineHolder.attachExternalSubtitle(uri.toString(), uri.lastPathSegment ?: "External Sub")
            toastBadge = "Loaded external subtitle"
        }
    }

    // Immersive full-screen system bars handling
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(controlsVisible, state.isPlaying, isLocked) {
        if (controlsVisible && state.isPlaying && !isLocked) {
            delay(prefs.controlsTimeoutMs)
            controlsVisible = false
        }
    }

    // Clear ephemeral badges
    LaunchedEffect(doubleTapHint) {
        if (doubleTapHint != null) { delay(700); doubleTapHint = null }
    }
    LaunchedEffect(toastBadge) {
        if (toastBadge != null) { delay(1800); toastBadge = null }
    }

    // Default orientation preference
    LaunchedEffect(prefs.defaultOrientation) {
        if (activity != null) {
            when (prefs.defaultOrientation) {
                "LANDSCAPE" -> { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; isLandscapeLocked = true }
                "PORTRAIT" -> { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; isLandscapeLocked = false }
                else -> Unit
            }
        }
    }

    val seekStepMs = prefs.seekIntervalSeconds * 1000L

    fun enterPip() {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val w = state.videoWidth.takeIf { it > 0 } ?: 16
            val h = state.videoHeight.takeIf { it > 0 } ?: 9
            val ratio = Rational(w.coerceIn(1, 239), h.coerceIn(1, 239))
            val safeRatio = if (ratio.toFloat() in 0.42f..2.38f) ratio else Rational(16, 9)
            runCatching {
                activity.enterPictureInPictureMode(
                    PictureInPictureParams.Builder().setAspectRatio(safeRatio).build()
                )
            }
        }
    }

    fun launchFloatingPlayer() {
        if (!MediaPermissions.canDrawOverlays(context)) {
            Toast.makeText(context, "Grant overlay permission to use Floating Player", Toast.LENGTH_SHORT).show()
            MediaPermissions.openOverlayPermissionSettings(context)
        } else {
            context.startService(Intent(context, FloatingPlayerService::class.java))
            onBack()
        }
    }

    fun captureScreenshot() {
        val surface = playerViewRef?.videoSurfaceView as? SurfaceView
        if (surface == null || surface.width <= 0 || surface.height <= 0) {
            toastBadge = "Screenshot unavailable on this surface"
            return
        }
        val bitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surface, bitmap, { copyResult ->
            if (copyResult == PixelCopy.SUCCESS) {
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "iSmartPlayer_${System.currentTimeMillis()}.png")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/iSmartPlayer")
                        }
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    if (uri != null) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                    }
                    toastBadge = "Screenshot saved to Pictures/iSmartPlayer"
                }.onFailure {
                    toastBadge = "Failed to save screenshot"
                }
            } else {
                toastBadge = "Screenshot failed (DRM or unsupported surface)"
            }
            bitmap.recycle()
        }, Handler(Looper.getMainLooper()))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video Surface
        if (!state.audioOnlyMode && player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(AndroidColor.BLACK)
                        playerViewRef = this
                    }
                },
                update = { pv ->
                    pv.player = player
                    pv.resizeMode = when (state.aspectRatioMode) {
                        AspectRatioMode.FIT, AspectRatioMode.ORIGINAL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AspectRatioMode.FILL, AspectRatioMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                        AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
                    }
                    pv.subtitleView?.let { sv ->
                        val typeface = when (prefs.subtitleFontFamily) {
                            "SERIF" -> Typeface.SERIF
                            "MONOSPACE" -> Typeface.MONOSPACE
                            else -> Typeface.SANS_SERIF
                        }
                        val edgeType = when {
                            prefs.subtitleOutlineEnabled -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            prefs.subtitleShadowEnabled -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            else -> CaptionStyleCompat.EDGE_TYPE_NONE
                        }
                        sv.setStyle(
                            CaptionStyleCompat(
                                prefs.subtitleTextColor.toInt(),
                                prefs.subtitleBgColor.toInt(),
                                AndroidColor.TRANSPARENT,
                                edgeType,
                                AndroidColor.BLACK,
                                typeface
                            )
                        )
                        sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.subtitleFontSizeSp)
                        sv.setBottomPaddingFraction(prefs.subtitleBottomPositionFraction)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val extraScaleX = when (state.aspectRatioMode) {
                            AspectRatioMode.RATIO_16_9 -> if (state.videoHeight > 0 && state.videoWidth > 0) {
                                val natural = state.videoWidth.toFloat() / state.videoHeight.toFloat()
                                (16f / 9f) / natural
                            } else 1f
                            AspectRatioMode.RATIO_4_3 -> if (state.videoHeight > 0 && state.videoWidth > 0) {
                                val natural = state.videoWidth.toFloat() / state.videoHeight.toFloat()
                                (4f / 3f) / natural
                            } else 1f
                            else -> 1f
                        }
                        scaleX = zoomScale * extraScaleX.coerceIn(0.6f, 1.8f)
                        scaleY = zoomScale
                        translationX = panX
                        translationY = panY
                    }
            )
        } else if (state.audioOnlyMode) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(84.dp))
                Spacer(Modifier.height(12.dp))
                Text("Audio-Only Playback", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(state.currentItem?.title.orEmpty(), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
            }
        }

        // Gesture Detection Layer (MX-inspired multi-zone non-conflicting gestures)
        if (!isLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Pinch zoom & pan when zoomed
                    .pointerInput(prefs.pinchZoomEnabled) {
                        if (!prefs.pinchZoomEnabled) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (event.changes.size >= 2) {
                                    val newScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                    zoomScale = newScale
                                    if (newScale <= 1.02f) {
                                        panX = 0f; panY = 0f
                                    } else {
                                        panX += panChange.x
                                        panY += panChange.y
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (zoomScale > 1.05f && event.changes.size == 1) {
                                    panX += panChange.x
                                    panY += panChange.y
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    // Tap, double-tap (left/center/right), long-press speed boost
                    .pointerInput(prefs.doubleTapSeekEnabled, prefs.doubleTapCenterPlayPause, prefs.longPressSpeedEnabled, seekStepMs) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                val frac = offset.x / width
                                when {
                                    frac < 0.35f && prefs.doubleTapSeekEnabled -> {
                                        viewModel.engineHolder.seekRelative(-seekStepMs)
                                        doubleTapHint = "-${prefs.seekIntervalSeconds}s"
                                    }
                                    frac > 0.65f && prefs.doubleTapSeekEnabled -> {
                                        viewModel.engineHolder.seekRelative(seekStepMs)
                                        doubleTapHint = "+${prefs.seekIntervalSeconds}s"
                                    }
                                    prefs.doubleTapCenterPlayPause -> {
                                        viewModel.engineHolder.togglePlayPause()
                                        doubleTapHint = if (state.isPlaying) "Paused" else "Playing"
                                    }
                                }
                            },
                            onLongPress = {
                                if (prefs.longPressSpeedEnabled && !isLongPressBoosting) {
                                    preBoostSpeed = state.playbackSpeed
                                    isLongPressBoosting = true
                                    viewModel.engineHolder.setPlaybackSpeed(prefs.tempSpeedBoost)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (isLongPressBoosting) {
                                    isLongPressBoosting = false
                                    viewModel.engineHolder.setPlaybackSpeed(preBoostSpeed)
                                }
                            }
                        )
                    }
                    // Horizontal drag seek
                    .pointerInput(prefs.seekGestureEnabled, prefs.gestureSensitivity) {
                        if (!prefs.seekGestureEnabled) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = {
                                if (zoomScale <= 1.05f) {
                                    seekBasePosMs = state.positionMs
                                    seekOverlayDelta = 0L
                                }
                            },
                            onDragEnd = {
                                val delta = seekOverlayDelta
                                if (delta != null && zoomScale <= 1.05f) {
                                    viewModel.engineHolder.seekTo(seekBasePosMs + delta)
                                }
                                seekOverlayDelta = null
                            },
                            onDragCancel = { seekOverlayDelta = null },
                            onHorizontalDrag = { _, dragAmount ->
                                if (zoomScale <= 1.05f) {
                                    val sensitivity = 90f * prefs.gestureSensitivity
                                    val added = (dragAmount * sensitivity).toLong()
                                    seekOverlayDelta = (seekOverlayDelta ?: 0L) + added
                                }
                            }
                        )
                    }
                    // Vertical drag brightness (left) / volume (right) / swipe-down minimize (center)
                    .pointerInput(prefs.brightnessGestureEnabled, prefs.volumeGestureEnabled, prefs.swipeDownMinimizeEnabled, prefs.gestureSensitivity) {
                        var activeZone = 0 // -1 left, 0 center, +1 right
                        var totalCenterDown = 0f
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                activeZone = when {
                                    offset.x < width * 0.35f -> -1
                                    offset.x > width * 0.65f -> 1
                                    else -> 0
                                }
                                totalCenterDown = 0f
                            },
                            onDragEnd = {
                                brightnessOverlay = null
                                volumeOverlay = null
                                if (activeZone == 0 && prefs.swipeDownMinimizeEnabled && zoomScale <= 1.05f && totalCenterDown > 220f) {
                                    enterPip()
                                }
                            },
                            onDragCancel = {
                                brightnessOverlay = null
                                volumeOverlay = null
                            },
                            onVerticalDrag = { _, dragAmount ->
                                if (zoomScale > 1.05f) return@detectVerticalDragGestures
                                val step = (-dragAmount / 520f) * prefs.gestureSensitivity
                                when (activeZone) {
                                    -1 -> if (prefs.brightnessGestureEnabled && activity != null) {
                                        val lp = activity.window.attributes
                                        val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                        val next = (current + step).coerceIn(0.02f, 1.0f)
                                        lp.screenBrightness = next
                                        activity.window.attributes = lp
                                        brightnessOverlay = next
                                    }
                                    1 -> if (prefs.volumeGestureEnabled) {
                                        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                        val next = (volumeOverlay ?: current).plus(step).coerceIn(0f, 1f)
                                        volumeOverlay = next
                                        audioManager.setStreamVolume(
                                            AudioManager.STREAM_MUSIC,
                                            (next * maxVolume).toInt().coerceIn(0, maxVolume),
                                            0
                                        )
                                    }
                                    0 -> totalCenterDown += dragAmount
                                }
                            }
                        )
                    }
            )
        } else {
            // Locked mode: tap shows unlock pill only
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures(onTap = { controlsVisible = !controlsVisible }) }
            )
        }

        // Gesture feedback HUDs
        brightnessOverlay?.let { b ->
            GestureVerticalPill(
                icon = Icons.Rounded.BrightnessHigh,
                fraction = b,
                label = "${(b * 100).toInt()}%",
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 36.dp)
            )
        }
        volumeOverlay?.let { v ->
            GestureVerticalPill(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                fraction = v,
                label = "${(v * 100).toInt()}%",
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 36.dp)
            )
        }
        seekOverlayDelta?.let { delta ->
            val target = (seekBasePosMs + delta).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(Formatters.formatSeekDelta(delta), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${Formatters.formatDuration(target)} / ${Formatters.formatDuration(state.durationMs)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (isLongPressBoosting) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp)
            ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${Formatters.formatSpeed(prefs.tempSpeedBoost)} Speed Boost", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        doubleTapHint?.let { hint ->
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = CircleShape,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(hint, color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
            }
        }
        toastBadge?.let { msg ->
            Surface(
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp)
            ) {
                Text(msg, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }

        // Buffering indicator
        if (state.isBuffering && state.errorMessage == null) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.Center))
        }

        // Error overlay with Retry
        state.errorMessage?.let { err ->
            Surface(
                color = Color.Black.copy(alpha = 0.86f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.align(Alignment.Center).padding(32.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Playback Error", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(err, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = onBack) { Text("Close") }
                        Button(onClick = viewModel.engineHolder::retry) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }

        // Playback Diagnostics HUD
        if (showStats && !isLocked) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(top = 74.dp, start = 16.dp)
            ) {
                val st = state.stats
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Decoder: ${if (st.isHardwareDecoder) "HW" else "SW"} (${st.decoderName})", color = Color(0xFF60A5FA), style = MaterialTheme.typography.labelSmall)
                    Text("Video: ${st.videoCodec} • ${st.resolution} • ${"%.1f".format(st.frameRate)} fps", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Text("Audio: ${st.audioCodec} • ${st.audioSampleRateHz} Hz • ${st.audioChannels}ch", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Text("Bitrate: ${Formatters.formatBitrate(st.videoBitrateBps)} • Drops: ${st.droppedFrames} • Buf: ${st.bufferedDurationMs / 1000}s", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLocked) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp)
                            .clickable { isLocked = false }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LockOpen, "Unlock", tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text("Unlock", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    // Top Toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)))
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                state.currentItem?.title ?: "iSmartPlayer",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.stats.resolution != "—") {
                                    Text(state.stats.resolution, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(
                                    if (state.stats.isHardwareDecoder) "HW" else "SW",
                                    color = Color(0xFF22D3EE),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (state.sleepTimerRemainingMs > 0L) {
                                    Text("Sleep ${Formatters.formatDuration(state.sleepTimerRemainingMs)}", color = Color(0xFFF59E0B), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        IconButton(onClick = { captureScreenshot() }) {
                            Icon(Icons.Rounded.CameraAlt, "Screenshot", tint = Color.White)
                        }
                        IconButton(onClick = { showBookmarkSheet = true }) {
                            Icon(Icons.Rounded.BookmarkAdd, "Bookmarks", tint = Color.White)
                        }
                        IconButton(onClick = { enterPip() }) {
                            Icon(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", tint = Color.White)
                        }
                        IconButton(onClick = { launchFloatingPlayer() }) {
                            Icon(Icons.Rounded.Tv, "Floating Player", tint = Color.White)
                        }
                        IconButton(onClick = { showStats = !showStats }) {
                            Icon(Icons.Rounded.Info, "Playback stats", tint = if (showStats) MaterialTheme.colorScheme.primary else Color.White)
                        }
                    }

                    // Bottom Controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        // Seek bar row
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(Formatters.formatDuration(state.positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = state.positionMs.coerceIn(0L, state.durationMs.coerceAtLeast(1L)).toFloat(),
                                onValueChange = { viewModel.engineHolder.seekTo(it.toLong()) },
                                valueRange = 0f..state.durationMs.coerceAtLeast(1L).toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            Text(Formatters.formatDuration(state.durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }

                        // Primary Transport Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { isLocked = true }) {
                                Icon(Icons.Rounded.Lock, "Lock screen", tint = Color.White)
                            }
                            IconButton(onClick = viewModel.engineHolder::previous) {
                                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            IconButton(onClick = { viewModel.engineHolder.seekRelative(-seekStepMs) }) {
                                Icon(Icons.Rounded.Replay10, "Rewind", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            IconButton(onClick = { viewModel.engineHolder.stepFrame(false) }) {
                                Icon(Icons.Rounded.FastRewind, "Step back frame", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp).clickable { viewModel.engineHolder.togglePlayPause() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { viewModel.engineHolder.stepFrame(true) }) {
                                Icon(Icons.Rounded.FastForward, "Step forward frame", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = { viewModel.engineHolder.seekRelative(seekStepMs) }) {
                                Icon(Icons.Rounded.Forward10, "Forward", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            IconButton(onClick = viewModel.engineHolder::next) {
                                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            IconButton(onClick = {
                                val next = viewModel.engineHolder.cycleAspectRatio()
                                zoomScale = 1f; panX = 0f; panY = 0f
                                toastBadge = "Aspect: ${next.label}"
                            }) {
                                Icon(Icons.Rounded.AspectRatio, "Aspect Ratio", tint = Color.White)
                            }
                        }

                        // Secondary Controls Bar
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerMiniChip(Icons.Rounded.Speed, Formatters.formatSpeed(state.playbackSpeed)) { showSpeedSheet = true }
                            PlayerMiniChip(Icons.Rounded.Subtitles, "Subs") { showSubtitleSheet = true }
                            PlayerMiniChip(Icons.Rounded.Audiotrack, "Audio") { showAudioSheet = true }
                            PlayerMiniChip(Icons.Rounded.Bedtime, "Sleep") { onOpenSleepTimer() }
                            IconButton(onClick = viewModel.engineHolder::cycleRepeatMode) {
                                Icon(
                                    if (state.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    "Repeat",
                                    tint = if (state.repeatMode != RepeatModeOption.OFF) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = viewModel.engineHolder::toggleShuffle) {
                                Icon(
                                    Icons.Rounded.Shuffle,
                                    "Shuffle",
                                    tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = {
                                activity?.let { act ->
                                    isLandscapeLocked = !isLandscapeLocked
                                    act.requestedOrientation = if (isLandscapeLocked) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    }
                                    toastBadge = if (isLandscapeLocked) "Landscape" else "Portrait"
                                }
                            }) {
                                Icon(Icons.Rounded.ScreenRotation, "Rotate", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Speed Sheet (0.25x - 4.0x)
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Playback Speed (${Formatters.formatSpeed(state.playbackSpeed)})", style = MaterialTheme.typography.titleLarge)
                Slider(
                    value = state.playbackSpeed,
                    onValueChange = { viewModel.engineHolder.setPlaybackSpeed(it) },
                    valueRange = 0.25f..4.0f
                )
                val presets = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)
                presets.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { spd ->
                            FilterChip(
                                selected = abs(state.playbackSpeed - spd) < 0.04f,
                                onClick = { viewModel.engineHolder.setPlaybackSpeed(spd) },
                                label = { Text(Formatters.formatSpeed(spd)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Subtitle Sheet (Embedded + External + File Picker + VLC-style Download + Sync Delay)
    if (showSubtitleSheet) {
        ModalBottomSheet(onDismissRequest = { showSubtitleSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Subtitles", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = false,
                        onClick = { subtitlePickerLauncher.launch(arrayOf("*/*")) },
                        label = { Text("Pick File") },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            subtitleQuery = state.currentItem?.title.orEmpty()
                            viewModel.refreshApiKeyStatus()
                            showSubtitleSheet = false
                            showSubtitleSearchDialog = true
                        },
                        label = { Text("Download") },
                        leadingIcon = { Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showSubtitleSheet = false; onOpenSubtitleSettings() },
                        label = { Text("Style") },
                        leadingIcon = { Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(16.dp)) }
                    )
                }

                Text("Subtitle Sync Delay: ${Formatters.formatDelayMs(state.subtitleDelayMs)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.subtitleDelayMs.toFloat(),
                    onValueChange = { viewModel.updateSubtitleDelay((it / 100f).toLong() * 100L) },
                    valueRange = -10000f..10000f
                )

                TextButton(onClick = { viewModel.engineHolder.selectSubtitleTrack(null); showSubtitleSheet = false }) {
                    Text(if (!state.subtitlesEnabled) "● Disable Subtitles (Active)" else "Disable Subtitles")
                }

                if (state.subtitleTracks.isNotEmpty()) {
                    Text("Embedded Tracks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    state.subtitleTracks.forEach { t ->
                        TextButton(onClick = { viewModel.engineHolder.selectSubtitleTrack(t); showSubtitleSheet = false }) {
                            Text((if (t.isSelected) "● " else "") + t.label)
                        }
                    }
                }
                if (state.externalSubtitles.isNotEmpty()) {
                    Text("External / Downloaded", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                    state.externalSubtitles.forEach { t ->
                        TextButton(onClick = { viewModel.engineHolder.selectSubtitleTrack(t); showSubtitleSheet = false }) {
                            Text((if (t.isSelected) "● " else "") + t.label)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // VLC-style Subtitle Search & Download Dialog
    if (showSubtitleSearchDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleSearchDialog = false },
            title = { Text("Download Subtitles (OpenSubtitles)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!subSearch.hasApiKey) {
                        Text(
                            "Paste your free OpenSubtitles.com API key (stored encrypted in Android Keystore):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it },
                                label = { Text("API Key") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.saveOpenSubtitlesApiKey(apiKeyDraft) }) { Text("Save") }
                        }
                    }
                    OutlinedTextField(
                        value = subtitleQuery,
                        onValueChange = { subtitleQuery = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = subtitleLang,
                        onValueChange = { subtitleLang = it },
                        label = { Text("Language code (e.g. en, hi, es, fr)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.searchSubtitles(subtitleQuery, subtitleLang) },
                        enabled = !subSearch.isSearching,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (subSearch.isSearching) "Searching…" else "Search Online Subtitles")
                    }
                    subSearch.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    subSearch.message?.let { Text(it, color = Color(0xFF22C55E), style = MaterialTheme.typography.bodySmall) }
                    if (subSearch.isDownloading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    LazyColumn(modifier = Modifier.height(200.dp)) {
                        items(subSearch.results) { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clickable { viewModel.downloadAndAttachSubtitle(item) }
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(item.releaseName.ifBlank { item.fileName }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.language.uppercase()} • ${item.format} • ${item.downloadCount} downloads", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubtitleSearchDialog = false }) { Text("Done") } }
        )
    }

    // Audio Sheet
    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Audio Controls", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mono Audio Downmix")
                    Switch(checked = state.monoAudio, onCheckedChange = viewModel::updateMonoAudio)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Audio-Only Playback")
                    Switch(checked = state.audioOnlyMode, onCheckedChange = { viewModel.engineHolder.toggleAudioOnlyMode() })
                }
                Text("Audio Delay: ${Formatters.formatDelayMs(state.audioDelayMs)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.audioDelayMs.toFloat(),
                    onValueChange = { viewModel.updateAudioDelay((it / 50f).toLong() * 50L) },
                    valueRange = 0f..2000f
                )
                Button(onClick = { showAudioSheet = false; onOpenEqualizer() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Equalizer, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Equalizer")
                }
                if (state.audioTracks.isNotEmpty()) {
                    Text("Audio Tracks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    state.audioTracks.forEach { t ->
                        TextButton(onClick = { viewModel.engineHolder.selectAudioTrack(t); showAudioSheet = false }) {
                            Text((if (t.isSelected) "● " else "") + t.label)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Bookmarks Sheet
    if (showBookmarkSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarkSheet = false }) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Bookmarks", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { viewModel.addBookmark("Mark ${Formatters.formatDuration(state.positionMs)}") }) {
                        Text("+ Add Here")
                    }
                }
                if (bookmarks.isEmpty()) {
                    Text("No bookmarks saved for this video yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    bookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.engineHolder.seekTo(bm.positionMs)
                                    showBookmarkSheet = false
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${bm.label} (${Formatters.formatDuration(bm.positionMs)})")
                            TextButton(onClick = { viewModel.deleteBookmark(bm.id) }) { Text("Remove") }
                        }
                    }
                }
                state.currentItem?.let { item ->
                    TextButton(onClick = { showBookmarkSheet = false; onOpenVideoInfo(item.uri) }) {
                        Text("Open full Video Information")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun GestureVerticalPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    fraction: Float,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(110.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.25f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction.coerceIn(0f, 1f))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PlayerMiniChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}
