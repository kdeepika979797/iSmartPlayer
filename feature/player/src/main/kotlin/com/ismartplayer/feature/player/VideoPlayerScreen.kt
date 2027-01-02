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
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.util.TypedValue
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import androidx.media3.ui.SubtitleView
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.designsystem.components.ConfirmDeleteDialog
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.model.DownloadStatus
import com.ismartplayer.domain.model.RepeatModeOption
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.playback.floating.FloatingPlayerService
import com.ismartplayer.playback.subtitle.SubtitleEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val coroutineScope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val thumbnailProvider = remember { SeekThumbnailProvider(context) }

    val state by viewModel.engineHolder.uiState.collectAsStateWithLifecycle()
    val player by viewModel.engineHolder.playerFlow.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val downloadedSubtitles by viewModel.downloadedSubtitles.collectAsStateWithLifecycle()
    val subSearch by viewModel.subtitleSearch.collectAsStateWithLifecycle()
    val currentDownload by viewModel.currentDownload.collectAsStateWithLifecycle()
    val downloadFeedback by viewModel.downloadFeedback.collectAsStateWithLifecycle()
    val qualityOptions by viewModel.qualityOptions.collectAsStateWithLifecycle()
    val isRemoteStream = MediaFormats.isRemoteStreamUri(state.currentItem?.uri)

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isLandscapeLocked by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(prefs.showStatsOverlay) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // MX-Player-grade zoom & pan states
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var isPinching by remember { mutableStateOf(false) }
    var zoomHudBadge by remember { mutableStateOf<String?>(null) }

    // Gesture & scrubbing visual states
    var brightnessOverlay by remember { mutableStateOf<Float?>(null) }
    var volumeOverlay by remember { mutableStateOf<Float?>(null) } // 0f..2f (1f..2f = software boost)
    var seekOverlayDelta by remember { mutableStateOf<Long?>(null) }
    var seekBasePosMs by remember { mutableLongStateOf(0L) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1f) }
    var doubleTapHint by remember { mutableStateOf<String?>(null) }
    var toastBadge by remember { mutableStateOf<String?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var scrubPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Sheets & Dialogs
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSubtitleSearchDialog by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var pendingDeleteSubtitle by remember { mutableStateOf<SubtitleDownloadItem?>(null) }
    var subtitleQuery by remember { mutableStateOf("") }
    var subtitleLang by remember { mutableStateOf(prefs.defaultSubtitleLanguage) }
    var seasonDraft by remember { mutableStateOf("") }
    var episodeDraft by remember { mutableStateOf("") }
    var apiKeyDraft by remember { mutableStateOf("") }

    val subtitlePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.engineHolder.attachExternalSubtitle(uri.toString(), uri.lastPathSegment ?: "External Sub")
        }
    }

    LaunchedEffect(state.subtitleStatusBanner) {
        val banner = state.subtitleStatusBanner ?: return@LaunchedEffect
        toastBadge = banner
        viewModel.engineHolder.clearSubtitleStatusBanner()
    }

    // Reset zoom/pan cleanly whenever switching to another video
    LaunchedEffect(state.currentItem?.uri) {
        zoomScale = 1f
        panX = 0f
        panY = 0f
        zoomHudBadge = null
        scrubPreviewBitmap = null
        isScrubbing = false
    }

    // Fetch live seek preview thumbnail while scrubbing local videos
    LaunchedEffect(isScrubbing, scrubPositionMs, state.currentItem?.uri) {
        if (isScrubbing && !isRemoteStream) {
            scrubPreviewBitmap = thumbnailProvider.getFrameAt(state.currentItem?.uri, scrubPositionMs)
        } else if (!isScrubbing) {
            scrubPreviewBitmap = null
        }
    }

    // Immersive full-screen system bars handling + thumbnail cache cleanup
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            thumbnailProvider.clear()
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(controlsVisible, state.isPlaying, isLocked, isScrubbing) {
        if (controlsVisible && state.isPlaying && !isLocked && !isScrubbing) {
            delay(prefs.controlsTimeoutMs)
            controlsVisible = false
        }
    }

    // Clear ephemeral badges
    LaunchedEffect(doubleTapHint) {
        if (doubleTapHint != null) { delay(700); doubleTapHint = null }
    }
    LaunchedEffect(toastBadge) {
        if (toastBadge != null) { delay(2200); toastBadge = null }
    }
    LaunchedEffect(zoomHudBadge, isPinching) {
        if (zoomHudBadge != null && !isPinching) { delay(900); zoomHudBadge = null }
    }
    LaunchedEffect(downloadFeedback) {
        downloadFeedback?.let {
            toastBadge = it
            viewModel.clearDownloadFeedback()
        }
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

    fun extraScaleXForAspect(): Float = when (state.aspectRatioMode) {
        AspectRatioMode.RATIO_16_9 -> if (state.videoHeight > 0 && state.videoWidth > 0) {
            val natural = state.videoWidth.toFloat() / state.videoHeight.toFloat()
            ((16f / 9f) / natural).coerceIn(0.6f, 1.8f)
        } else 1f
        AspectRatioMode.RATIO_4_3 -> if (state.videoHeight > 0 && state.videoWidth > 0) {
            val natural = state.videoWidth.toFloat() / state.videoHeight.toFloat()
            ((4f / 3f) / natural).coerceIn(0.6f, 1.8f)
        } else 1f
        else -> 1f
    }

    fun clampPan(x: Float, y: Float, scale: Float, containerW: Float, containerH: Float): Pair<Float, Float> {
        val effX = scale * extraScaleXForAspect()
        val maxX = ((containerW * (effX - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((containerH * (scale - 1f)) / 2f).coerceAtLeast(0f)
        return x.coerceIn(-maxX, maxX) to y.coerceIn(-maxY, maxY)
    }

    fun animateResetZoom() {
        val startScale = zoomScale
        val startX = panX
        val startY = panY
        coroutineScope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium)
            ) { t, _ ->
                zoomScale = startScale + (1f - startScale) * t
                panX = startX * (1f - t)
                panY = startY * (1f - t)
            }
            zoomScale = 1f; panX = 0f; panY = 0f
            zoomHudBadge = "100%"
        }
    }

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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val isCompact = maxWidth < 600.dp
        val isShortHeight = maxHeight < 480.dp

        // 1. Video Surface (transformed by zoom & pan; internal subtitleView hidden so subs NEVER zoom!)
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        var wasStopped by remember { mutableStateOf(false) }

        LaunchedEffect(state.currentItem?.uri, player) {
            if (player == null && state.currentItem != null) {
                viewModel.engineHolder.recoverIfNeeded()
            }
        }

        DisposableEffect(lifecycleOwner, player, state.audioOnlyMode) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                        wasStopped = true
                        playerViewRef?.onPause()
                    }
                    androidx.lifecycle.Lifecycle.Event.ON_START -> {
                        val pv = playerViewRef
                        pv?.onResume()
                        if (wasStopped) {
                            wasStopped = false
                            val p = player
                            if (p == null && state.currentItem != null) {
                                viewModel.engineHolder.recoverIfNeeded()
                            } else if (p != null && pv != null && !state.audioOnlyMode) {
                                if (p.playbackState == androidx.media3.common.Player.STATE_IDLE && p.mediaItemCount > 0) {
                                    p.prepare()
                                }
                                // Re-bind Media3 output to the newly recreated SurfaceView holder so frames never freeze.
                                pv.player = null
                                pv.player = p
                                if (!p.isPlaying && p.isCurrentMediaItemSeekable && p.duration > 0L) {
                                    p.seekTo(p.currentPosition)
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        if (!state.audioOnlyMode && player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setKeepContentOnPlayerReset(true)
                        setShutterBackgroundColor(AndroidColor.BLACK)
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(AndroidColor.BLACK)
                        subtitleView?.visibility = View.GONE
                        playerViewRef = this
                    }
                },
                update = { pv ->
                    playerViewRef = pv
                    if (pv.player !== player) {
                        pv.player = player
                    }
                    pv.subtitleView?.visibility = View.GONE
                    pv.resizeMode = when (state.aspectRatioMode) {
                        AspectRatioMode.FIT, AspectRatioMode.ORIGINAL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AspectRatioMode.FILL, AspectRatioMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                        AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
                    }
                },
                onRelease = { pv ->
                    pv.player = null
                    if (playerViewRef === pv) playerViewRef = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val extraScaleX = extraScaleXForAspect()
                        scaleX = zoomScale * extraScaleX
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

        // 2. Un-Zoomed Subtitle Layer (keeps subtitles crisp and centered at any zoom level!)
        if (state.subtitlesEnabled && !state.audioOnlyMode) {
            val showLiveAi = state.liveCaption.active && state.liveCaption.text.isNotBlank()
            if (showLiveAi || state.hasRichAssOverlay) {
                val composeFontFamily = when (prefs.subtitleFontFamily) {
                    "SERIF" -> FontFamily.Serif
                    "MONOSPACE" -> FontFamily.Monospace
                    else -> FontFamily.SansSerif
                }
                val cuesToRender = if (showLiveAi) {
                    listOf(
                        com.ismartplayer.playback.subtitle.StyledAssCue(
                            startMs = 0L,
                            endMs = Long.MAX_VALUE,
                            spans = listOf(com.ismartplayer.playback.subtitle.AssTextSpan(text = state.liveCaption.text))
                        )
                    )
                } else {
                    state.styledAssCues
                }
                AssSubtitleOverlay(
                    cues = cuesToRender,
                    fontSizeScale = (prefs.subtitleFontSizeSp / 18f).coerceIn(0.6f, 2.2f),
                    useUserStyle = showLiveAi || !state.isAssRichSubtitle,
                    userTextColor = Color(prefs.subtitleTextColor.toInt()),
                    userBgColor = Color(prefs.subtitleBgColor.toInt()),
                    userFontFamily = composeFontFamily,
                    userFontSizeSp = prefs.subtitleFontSizeSp,
                    userOutlineEnabled = prefs.subtitleOutlineEnabled,
                    userShadowEnabled = prefs.subtitleShadowEnabled,
                    userBottomPositionFraction = prefs.subtitleBottomPositionFraction,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        SubtitleView(ctx).apply {
                            setUserDefaultStyle()
                            setUserDefaultTextSize()
                            setApplyEmbeddedStyles(true)
                            setApplyEmbeddedFontSizes(true)
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { sv ->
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
                        if (sv.tag !== state.subtitleCues) {
                            sv.tag = state.subtitleCues
                            sv.setCues(state.subtitleCues)
                            sv.invalidate()
                            sv.requestLayout()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 3. Gesture Detection Layer (MX-Player centroid zoom, clamped pan, 200% volume boost)
        if (!isLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Focal-point pinch zoom (0.5x..8.0x) & conflict-free clamped single-finger pan
                    .pointerInput(prefs.pinchZoomEnabled, state.aspectRatioMode, state.videoWidth, state.videoHeight) {
                        if (!prefs.pinchZoomEnabled) return@pointerInput
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var dragAccum = 0f
                            var panningConsumed = false
                            var pinchedThisGesture = false
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    pinchedThisGesture = true
                                    isPinching = true
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val oldScale = zoomScale
                                    val newScale = (oldScale * zoomChange).coerceIn(0.5f, 8.0f)
                                    val ratio = if (oldScale > 0f) newScale / oldScale else 1f
                                    val focal = Offset(centroid.x - containerW / 2f, centroid.y - containerH / 2f)
                                    val rawX = (panX - focal.x) * ratio + focal.x + panChange.x
                                    val rawY = (panY - focal.y) * ratio + focal.y + panChange.y
                                    val (clampedX, clampedY) = clampPan(rawX, rawY, newScale, containerW, containerH)
                                    zoomScale = newScale
                                    panX = clampedX
                                    panY = clampedY
                                    zoomHudBadge = "${(newScale * 100f).roundToInt()}%"
                                    event.changes.forEach { it.consume() }
                                } else if (zoomScale > 1.04f && pressedCount == 1 && !pinchedThisGesture) {
                                    val panChange = event.calculatePan()
                                    dragAccum += panChange.getDistance()
                                    if (panningConsumed || dragAccum > touchSlop) {
                                        panningConsumed = true
                                        val (clampedX, clampedY) = clampPan(
                                            panX + panChange.x,
                                            panY + panChange.y,
                                            zoomScale,
                                            containerW,
                                            containerH
                                        )
                                        panX = clampedX
                                        panY = clampedY
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (pinchedThisGesture) {
                                isPinching = false
                                // Soft-snap neatly to 100% if released very close to natural fit
                                if (zoomScale in 0.94f..1.06f) {
                                    zoomScale = 1f; panX = 0f; panY = 0f
                                    zoomHudBadge = "100%"
                                }
                            }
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
                                if (prefs.longPressSpeedEnabled && !isLongPressBoosting && zoomScale <= 1.05f) {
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
                    // Horizontal drag seek (disabled while zoomed so panning owns it)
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
                    // Vertical drag brightness (left) / volume + 200% boost (right) / minimize (center)
                    .pointerInput(prefs.brightnessGestureEnabled, prefs.volumeGestureEnabled, prefs.swipeDownMinimizeEnabled, prefs.gestureSensitivity) {
                        var activeZone = 0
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
                                val step = (-dragAmount / 480f) * prefs.gestureSensitivity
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
                                        val sysFrac = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                        val currentCombined = if (state.volumeBoostPercent > 100 && sysFrac >= 0.99f) {
                                            state.volumeBoostPercent / 100f
                                        } else {
                                            sysFrac
                                        }
                                        val maxCap = if (state.volumeBoostSupported) 2.0f else 1.0f
                                        val next = (volumeOverlay ?: currentCombined).plus(step).coerceIn(0f, maxCap)
                                        volumeOverlay = next
                                        if (next <= 1.0f) {
                                            audioManager.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                (next * maxVolume).roundToInt().coerceIn(0, maxVolume),
                                                0
                                            )
                                            if (state.volumeBoostPercent > 100) {
                                                viewModel.engineHolder.setVolumeBoostPercent(100)
                                            }
                                        } else {
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVolume, 0)
                                            val boostPct = (next * 100f).roundToInt().coerceIn(100, 200)
                                            viewModel.engineHolder.setVolumeBoostPercent(boostPct)
                                        }
                                    }
                                    0 -> totalCenterDown += dragAmount
                                }
                            }
                        )
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures(onTap = { controlsVisible = !controlsVisible }) }
            )
        }

        // 4. Gesture Feedback HUDs
        brightnessOverlay?.let { b ->
            GestureVerticalPill(
                icon = Icons.Rounded.BrightnessHigh,
                fraction = b,
                label = "${(b * 100).toInt()}%",
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                    .padding(start = 28.dp)
            )
        }
        volumeOverlay?.let { v ->
            val isBoosted = v > 1.005f
            GestureVerticalPill(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                fraction = if (isBoosted) (v / 2f).coerceIn(0f, 1f) else v.coerceIn(0f, 1f),
                label = if (isBoosted) "${(v * 100).roundToInt()}%\nBOOST" else "${(v * 100).roundToInt()}%",
                accentColor = if (isBoosted) Color(0xFFFF9100) else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                    .padding(end = 28.dp)
            )
        }
        seekOverlayDelta?.let { delta ->
            val target = (seekBasePosMs + delta).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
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
        // Live Zoom HUD badge while pinching
        AnimatedVisibility(
            visible = zoomHudBadge != null,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.85f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.80f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "Zoom ${zoomHudBadge.orEmpty()}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }
        // Persistent one-tap Reset Zoom pill while zoomed (even when controls are hidden)
        AnimatedVisibility(
            visible = !isLocked && (abs(zoomScale - 1f) > 0.05f || abs(panX) > 4f || abs(panY) > 4f),
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(top = 66.dp, end = 16.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { animateResetZoom() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.ZoomOutMap, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("${(zoomScale * 100f).roundToInt()}% • Reset", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (isLongPressBoosting) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 64.dp)
            ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${Formatters.formatSpeed(prefs.tempSpeedBoost)} Speed Boost", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        doubleTapHint?.let { hint ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(hint, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
            }
        }
        toastBadge?.let { msg ->
            Surface(
                color = Color.Black.copy(alpha = 0.84f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 72.dp, start = 16.dp, end = 16.dp)
            ) {
                Text(msg, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }

        // Buffering indicator
        if (state.isBuffering && state.errorMessage == null) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.Center))
        }

        // Auto-Play Next 5s Countdown Overlay
        state.autoPlayNextCountdownSec?.let { sec ->
            AutoPlayCountdownCard(
                secondsRemaining = sec,
                nextTitle = state.currentItem?.title ?: "Next Video",
                onPlayNow = viewModel.engineHolder::playNextCountdownNow,
                onCancel = viewModel.engineHolder::cancelAutoPlayCountdown,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 24.dp)
            )
        }

        // Error Overlay with one-tap "Retry with FFmpeg SW" button!
        state.errorMessage?.let { err ->
            Surface(
                color = Color(0xEB0B0F17),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 440.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Playback Error", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(err, color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                toastBadge = "Switching to FFmpeg software decoding…"
                                viewModel.engineHolder.retryWithSoftwareDecoding()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry with FFmpeg SW")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onBack,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Close", color = Color.White)
                            }
                            OutlinedButton(
                                onClick = viewModel.engineHolder::retry,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Refresh, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // Playback Diagnostics HUD
        if (showStats && !isLocked) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 74.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 320.dp)
            ) {
                val st = state.stats
                val decLabel = when {
                    st.isHardwareDecoder -> "HW"
                    st.decoderName.contains("ffmpeg", ignoreCase = true) -> "FFmpeg SW"
                    else -> "SW"
                }
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Decoder: $decLabel (${st.decoderName})", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Video: ${st.videoCodec} • ${st.resolution} • ${"%.1f".format(st.frameRate)} fps", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Audio: ${st.audioCodec} • ${st.audioSampleRateHz} Hz • ${st.audioChannels}ch", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Bitrate: ${Formatters.formatBitrate(st.videoBitrateBps)} • Drops: ${st.droppedFrames} • Buf: ${st.bufferedDurationMs / 1000}s", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // 5. Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp)
                            .clickable { isLocked = false }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LockOpen, "Unlock", tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                val decoderBadge = when {
                    state.stats.isHardwareDecoder -> "HW"
                    state.stats.decoderName.contains("ffmpeg", ignoreCase = true) -> "FFmpeg"
                    else -> "SW"
                }

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top Toolbar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.86f), Color.Transparent)))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.displayCutout)
                                .padding(horizontal = 8.dp, vertical = if (isShortHeight) 4.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.size(if (isShortHeight) 40.dp else 44.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                            }
                            Column(
                                modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = state.currentItem?.title ?: "iSmartPlayer",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (state.stats.resolution != "—") {
                                        PlayerHeaderPill(state.stats.resolution, MaterialTheme.colorScheme.primary)
                                    }
                                    PlayerHeaderPill(
                                        decoderBadge,
                                        if (state.stats.isHardwareDecoder) Color(0xFF22D3EE) else Color(0xFF34D399)
                                    )
                                    if (state.volumeBoostPercent > 100) {
                                        PlayerHeaderPill("${state.volumeBoostPercent}% VOL", Color(0xFFFF9100))
                                    }
                                    if (state.hasAbRepeat) {
                                        PlayerHeaderPill("A-B", Color(0xFFC6FF00))
                                    }
                                    if (state.sleepTimerRemainingMs > 0L) {
                                        PlayerHeaderPill("Sleep ${Formatters.formatDuration(state.sleepTimerRemainingMs)}", Color(0xFFF59E0B))
                                    }
                                }
                            }
                            if (!isCompact) {
                                if (isRemoteStream) {
                                    val dlIcon = when (currentDownload?.status) {
                                        DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> Icons.Rounded.Pause
                                        else -> Icons.Rounded.Download
                                    }
                                    val dlTint = when (currentDownload?.status) {
                                        DownloadStatus.COMPLETED -> Color(0xFF22C55E)
                                        DownloadStatus.PAUSED -> Color(0xFFF59E0B)
                                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
                                        else -> Color.White
                                    }
                                    IconButton(
                                        onClick = {
                                            when (currentDownload?.status) {
                                                DownloadStatus.DOWNLOADING,
                                                DownloadStatus.QUEUED,
                                                DownloadStatus.PAUSED,
                                                DownloadStatus.COMPLETED -> showDownloadDialog = true
                                                DownloadStatus.FAILED -> viewModel.retryCurrentStreamDownload()
                                                else -> viewModel.startCurrentStreamDownload()
                                            }
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(dlIcon, "Download stream", tint = dlTint, modifier = Modifier.size(21.dp))
                                    }
                                }
                                IconButton(onClick = { showQueueSheet = true }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Up Next Queue", tint = Color.White, modifier = Modifier.size(21.dp))
                                }
                                IconButton(onClick = { captureScreenshot() }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.CameraAlt, "Screenshot", tint = Color.White, modifier = Modifier.size(21.dp))
                                }
                                IconButton(onClick = { showBookmarkSheet = true }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.BookmarkAdd, "Bookmarks", tint = Color.White, modifier = Modifier.size(21.dp))
                                }
                            }
                            IconButton(onClick = { enterPip() }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.MoreVert, "More player options", tint = Color.White)
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    if (isRemoteStream) {
                                        val dl = currentDownload
                                        val dlMenuText = when (dl?.status) {
                                            DownloadStatus.DOWNLOADING -> {
                                                val pct = dl.progressPercent
                                                if (pct != null) "Downloading ($pct%) — Manage" else "Downloading… — Manage"
                                            }
                                            DownloadStatus.PAUSED -> "Download Paused — Manage"
                                            DownloadStatus.QUEUED -> "Download Queued — Manage"
                                            DownloadStatus.COMPLETED -> "Downloaded Offline"
                                            DownloadStatus.FAILED -> "Retry Stream Download"
                                            else -> "Download Video for Offline"
                                        }
                                        DropdownMenuItem(
                                            text = { Text(dlMenuText) },
                                            leadingIcon = {
                                                Icon(
                                                    if (dl?.status == DownloadStatus.COMPLETED) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                                    null
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                when (dl?.status) {
                                                    DownloadStatus.DOWNLOADING,
                                                    DownloadStatus.QUEUED,
                                                    DownloadStatus.PAUSED,
                                                    DownloadStatus.COMPLETED -> showDownloadDialog = true
                                                    DownloadStatus.FAILED -> viewModel.retryCurrentStreamDownload()
                                                    else -> viewModel.startCurrentStreamDownload()
                                                }
                                            }
                                        )
                                        HorizontalDivider()
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Up Next Queue (${state.queue.size})") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                                        onClick = { showOverflowMenu = false; showQueueSheet = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Capture Screenshot") },
                                        leadingIcon = { Icon(Icons.Rounded.CameraAlt, null) },
                                        onClick = { showOverflowMenu = false; captureScreenshot() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Bookmarks") },
                                        leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, null) },
                                        onClick = { showOverflowMenu = false; showBookmarkSheet = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Floating Player") },
                                        leadingIcon = { Icon(Icons.Rounded.Tv, null) },
                                        onClick = { showOverflowMenu = false; launchFloatingPlayer() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (showStats) "Hide Stats HUD" else "Show Stats HUD") },
                                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                        onClick = { showOverflowMenu = false; showStats = !showStats }
                                    )
                                    state.currentItem?.let { item ->
                                        DropdownMenuItem(
                                            text = { Text("Video Information") },
                                            leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                            onClick = { showOverflowMenu = false; onOpenVideoInfo(item.uri) }
                                        )
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Use FFmpeg Software Decoder") },
                                        leadingIcon = { Icon(Icons.Rounded.Speed, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            toastBadge = "Switching to FFmpeg SW decoding…"
                                            viewModel.engineHolder.retryWithSoftwareDecoding()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (state.audioOnlyMode) "Switch to Video Mode" else "Audio-Only Mode") },
                                        leadingIcon = { Icon(Icons.Rounded.Headphones, null) },
                                        onClick = { showOverflowMenu = false; viewModel.engineHolder.toggleAudioOnlyMode() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Equalizer") },
                                        leadingIcon = { Icon(Icons.Rounded.Equalizer, null) },
                                        onClick = { showOverflowMenu = false; onOpenEqualizer() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Subtitle Settings") },
                                        leadingIcon = { Icon(Icons.Rounded.Subtitles, null) },
                                        onClick = { showOverflowMenu = false; onOpenSubtitleSettings() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sleep Timer") },
                                        leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                                        onClick = { showOverflowMenu = false; onOpenSleepTimer() }
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Controls
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                                .padding(horizontal = 14.dp, vertical = if (isShortHeight) 4.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isShortHeight) 2.dp else 8.dp)
                        ) {
                            // Live Seek-Bar Thumbnail Preview Card
                            val durSafe = state.durationMs.coerceAtLeast(1L)
                            val shownPos = if (isScrubbing) scrubPositionMs else state.positionMs.coerceIn(0L, durSafe)
                            val seekFrac = (shownPos.toFloat() / durSafe.toFloat()).coerceIn(0f, 1f)
                            SeekPreviewCard(
                                visible = isScrubbing,
                                positionMs = scrubPositionMs,
                                thumbnail = scrubPreviewBitmap,
                                fraction = seekFrac
                            )

                            // Seek bar row with A-B markers
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = Formatters.formatDuration(shownPos),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )
                                Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                    Slider(
                                        value = shownPos.toFloat(),
                                        onValueChange = {
                                            isScrubbing = true
                                            scrubPositionMs = it.toLong()
                                        },
                                        onValueChangeFinished = {
                                            viewModel.engineHolder.seekTo(scrubPositionMs)
                                            isScrubbing = false
                                        },
                                        valueRange = 0f..durSafe.toFloat(),
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary,
                                            inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    // A-B Repeat markers overlay along track
                                    if (state.repeatStartMs != null || state.repeatEndMs != null) {
                                        Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
                                            val start = state.repeatStartMs
                                            val end = state.repeatEndMs
                                            val y = size.height / 2f
                                            if (start != null && end != null && end > start) {
                                                val sx = (start.toFloat() / durSafe) * size.width
                                                val ex = (end.toFloat() / durSafe) * size.width
                                                drawLine(
                                                    color = Color(0xFFC6FF00).copy(alpha = 0.85f),
                                                    start = Offset(sx, y),
                                                    end = Offset(ex, y),
                                                    strokeWidth = 6f
                                                )
                                            }
                                            start?.let {
                                                val sx = (it.toFloat() / durSafe) * size.width
                                                drawCircle(color = Color(0xFF00E676), radius = 6f, center = Offset(sx, y))
                                            }
                                            end?.let {
                                                val ex = (it.toFloat() / durSafe) * size.width
                                                drawCircle(color = Color(0xFFFF9100), radius = 6f, center = Offset(ex, y))
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = Formatters.formatDuration(state.durationMs),
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )
                            }

                            // Primary Transport Row with animated play/pause scale bounce
                            val playScale by animateFloatAsState(
                                targetValue = if (state.isPlaying) 1.0f else 1.05f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "playButtonScale"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(
                                    if (isCompact) 12.dp else 24.dp,
                                    Alignment.CenterHorizontally
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val navBtnSize = if (isShortHeight) 38.dp else 46.dp
                                val playBtnSize = if (isShortHeight) 48.dp else 64.dp
                                val playIconSize = if (isShortHeight) 28.dp else 36.dp
                                IconButton(onClick = viewModel.engineHolder::previous, modifier = Modifier.size(navBtnSize)) {
                                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(if (isShortHeight) 24.dp else 30.dp))
                                }
                                IconButton(onClick = { viewModel.engineHolder.seekRelative(-seekStepMs) }, modifier = Modifier.size(navBtnSize)) {
                                    Icon(Icons.Rounded.Replay10, "Rewind", tint = Color.White, modifier = Modifier.size(if (isShortHeight) 22.dp else 28.dp))
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Transparent,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier
                                        .size(playBtnSize)
                                        .graphicsLayer { scaleX = playScale; scaleY = playScale }
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                                            )
                                        )
                                        .clickable { viewModel.engineHolder.togglePlayPause() }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "Play/Pause",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(playIconSize)
                                        )
                                    }
                                }
                                IconButton(onClick = { viewModel.engineHolder.seekRelative(seekStepMs) }, modifier = Modifier.size(navBtnSize)) {
                                    Icon(Icons.Rounded.Forward10, "Forward", tint = Color.White, modifier = Modifier.size(if (isShortHeight) 22.dp else 28.dp))
                                }
                                IconButton(onClick = viewModel.engineHolder::next, modifier = Modifier.size(navBtnSize)) {
                                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(if (isShortHeight) 24.dp else 30.dp))
                                }
                            }

                            // Secondary Scrollable Pill Bar
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                item {
                                    PlayerMiniChip(Icons.Rounded.Lock, "Lock") { isLocked = true }
                                }
                                item {
                                    PlayerMiniChip(Icons.Rounded.AspectRatio, state.aspectRatioMode.label) {
                                        val next = viewModel.engineHolder.cycleAspectRatio()
                                        zoomScale = 1f; panX = 0f; panY = 0f
                                        toastBadge = "Aspect: ${next.label}"
                                    }
                                }
                                item {
                                    val abLabel = when {
                                        state.hasAbRepeat -> "A-B ✓"
                                        state.repeatStartMs != null -> "Set B"
                                        else -> "A-B"
                                    }
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.Loop,
                                        label = abLabel,
                                        highlighted = state.repeatStartMs != null || state.hasAbRepeat
                                    ) {
                                        when {
                                            state.repeatStartMs == null -> {
                                                val a = viewModel.engineHolder.setRepeatPointA()
                                                toastBadge = "A set: ${Formatters.formatDuration(a)}"
                                            }
                                            state.repeatEndMs == null -> {
                                                val b = viewModel.engineHolder.setRepeatPointB()
                                                toastBadge = if (b != null) {
                                                    "Looping ${Formatters.formatDuration(state.repeatStartMs ?: 0L)} → ${Formatters.formatDuration(b)}"
                                                } else {
                                                    "Seek forward at least 0.5s to set B"
                                                }
                                            }
                                            else -> {
                                                viewModel.engineHolder.clearAbRepeat()
                                                toastBadge = "A-B repeat cleared"
                                            }
                                        }
                                    }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.Speed,
                                        label = Formatters.formatSpeed(state.playbackSpeed),
                                        highlighted = abs(state.playbackSpeed - 1f) > 0.04f
                                    ) { showSpeedSheet = true }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.Subtitles,
                                        label = if (state.hasRichAssOverlay && state.isAssRichSubtitle) "ASS+" else "Subs",
                                        highlighted = state.subtitlesEnabled
                                    ) { showSubtitleSheet = true }
                                }
                                item {
                                    PlayerMiniChip(Icons.Rounded.Audiotrack, "Audio") { showAudioSheet = true }
                                }
                                item {
                                    PlayerMiniChip(Icons.AutoMirrored.Rounded.QueueMusic, "Queue (${state.queue.size})") {
                                        showQueueSheet = true
                                    }
                                }
                                if (isRemoteStream) {
                                    item {
                                        val dl = currentDownload
                                        val label = when (dl?.status) {
                                            DownloadStatus.QUEUED -> "Queued"
                                            DownloadStatus.DOWNLOADING -> dl.progressPercent?.let { "$it%" } ?: "Saving…"
                                            DownloadStatus.PAUSED -> "Paused"
                                            DownloadStatus.COMPLETED -> "Saved"
                                            DownloadStatus.FAILED -> "Retry DL"
                                            else -> "Download"
                                        }
                                        val icon = when (dl?.status) {
                                            DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                                            DownloadStatus.PAUSED -> Icons.Rounded.PlayArrow
                                            else -> Icons.Rounded.Download
                                        }
                                        val activeHighlight = dl?.status in setOf(
                                            DownloadStatus.QUEUED,
                                            DownloadStatus.DOWNLOADING,
                                            DownloadStatus.PAUSED,
                                            DownloadStatus.COMPLETED
                                        )
                                        PlayerMiniChip(
                                            icon = icon,
                                            label = label,
                                            highlighted = activeHighlight
                                        ) {
                                            when (dl?.status) {
                                                DownloadStatus.QUEUED,
                                                DownloadStatus.DOWNLOADING,
                                                DownloadStatus.PAUSED,
                                                DownloadStatus.COMPLETED -> showDownloadDialog = true
                                                DownloadStatus.FAILED -> viewModel.retryCurrentStreamDownload()
                                                else -> viewModel.startCurrentStreamDownload()
                                            }
                                        }
                                    }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.ScreenRotation,
                                        label = if (isLandscapeLocked) "Landscape" else "Rotate"
                                    ) {
                                        activity?.let { act ->
                                            isLandscapeLocked = !isLandscapeLocked
                                            act.requestedOrientation = if (isLandscapeLocked) {
                                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                            } else {
                                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            }
                                            toastBadge = if (isLandscapeLocked) "Landscape" else "Portrait"
                                        }
                                    }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = if (state.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                        label = when (state.repeatMode) {
                                            RepeatModeOption.OFF -> "Repeat"
                                            RepeatModeOption.ONE -> "One"
                                            RepeatModeOption.ALL -> "All"
                                        },
                                        highlighted = state.repeatMode != RepeatModeOption.OFF
                                    ) { viewModel.engineHolder.cycleRepeatMode() }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.Shuffle,
                                        label = "Shuffle",
                                        highlighted = state.shuffleEnabled
                                    ) { viewModel.engineHolder.toggleShuffle() }
                                }
                                item {
                                    PlayerMiniChip(
                                        icon = Icons.Rounded.Bedtime,
                                        label = if (state.sleepTimerRemainingMs > 0L) Formatters.formatDuration(state.sleepTimerRemainingMs) else "Sleep",
                                        highlighted = state.sleepTimerRemainingMs > 0L
                                    ) { onOpenSleepTimer() }
                                }
                                item {
                                    PlayerMiniChip(Icons.Rounded.FastRewind, "Frame -") {
                                        viewModel.engineHolder.stepFrame(false)
                                    }
                                }
                                item {
                                    PlayerMiniChip(Icons.Rounded.FastForward, "Frame +") {
                                        viewModel.engineHolder.stepFrame(true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Queue Sheet
    if (showQueueSheet) {
        UpNextQueueSheet(
            queue = state.queue,
            currentIndex = state.currentIndex,
            onJumpTo = { idx ->
                viewModel.engineHolder.jumpToQueueIndex(idx)
                showQueueSheet = false
            },
            onRemove = viewModel.engineHolder::removeFromQueue,
            onClearUpcoming = viewModel.engineHolder::clearUpcomingQueue,
            onDismiss = { showQueueSheet = false }
        )
    }

    // Speed Sheet (0.25x - 4.0x)
    if (showSpeedSheet) {
        val speedSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }, sheetState = speedSheetState) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                                label = { Text(Formatters.formatSpeed(spd), maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Subtitle Sheet
    if (showSubtitleSheet) {
        val activeNormUri = state.activeExternalSubtitleUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
        val downloadedNormPaths = remember(downloadedSubtitles) {
            downloadedSubtitles.map { SubtitleEngine.normalizeSubtitleKey(it.localFilePath) }.toSet()
        }
        val visibleExternalSubs = remember(state.externalSubtitles, downloadedNormPaths) {
            state.externalSubtitles.filter { ext ->
                val extNorm = ext.externalUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
                extNorm == null || extNorm !in downloadedNormPaths
            }
        }
        val totalSubtitleCount = downloadedSubtitles.size + visibleExternalSubs.size + state.subtitleTracks.size

        val subtitleSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showSubtitleSheet = false }, sheetState = subtitleSheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (totalSubtitleCount > 0) "Subtitles ($totalSubtitleCount available)" else "Subtitles",
                    style = MaterialTheme.typography.titleLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.liveCaption.active,
                            onClick = {
                                viewModel.engineHolder.toggleLiveCaptions()
                            },
                            label = {
                                Text(
                                    when {
                                        state.liveCaption.loadingModel -> "Loading AI…"
                                        state.liveCaption.active -> "Live AI (On)"
                                        else -> "Live AI"
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.asrGeneration.generating,
                            onClick = {
                                if (state.asrGeneration.generating) {
                                    viewModel.engineHolder.cancelAsrGeneration()
                                } else {
                                    viewModel.engineHolder.generateAiSubtitlesForCurrent()
                                }
                            },
                            label = {
                                Text(if (state.asrGeneration.generating) "Cancel AI .SRT" else "Gen .SRT (AI)")
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { subtitlePickerLauncher.launch(arrayOf("*/*")) },
                            label = { Text("Pick File") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                val hint = Formatters.parseEpisodeHint(state.currentItem?.title.orEmpty())
                                subtitleQuery = hint.query
                                seasonDraft = hint.season?.toString().orEmpty()
                                episodeDraft = hint.episode?.toString().orEmpty()
                                viewModel.refreshApiKeyStatus()
                                showSubtitleSheet = false
                                showSubtitleSearchDialog = true
                            },
                            label = { Text("Download") },
                            leadingIcon = { Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { showSubtitleSheet = false; onOpenSubtitleSettings() },
                            label = { Text("Style / AI Packs") },
                            leadingIcon = { Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }

                if (state.liveCaption.active || state.liveCaption.errorMessage != null) {
                    val isErr = state.liveCaption.errorMessage != null
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isErr) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.liveCaption.errorMessage
                                    ?: state.liveCaption.statusMessage
                                    ?: "Live AI captions active",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            if (isErr) {
                                TextButton(onClick = { showSubtitleSheet = false; onOpenSubtitleSettings() }) {
                                    Text("Get Packs")
                                }
                            }
                        }
                    }
                }

                if (state.asrGeneration.generating || state.asrGeneration.errorMessage != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = state.asrGeneration.errorMessage
                                ?: state.asrGeneration.statusMessage
                                ?: "Generating offline .SRT…",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.asrGeneration.errorMessage != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                        if (state.asrGeneration.generating) {
                            LinearProgressIndicator(
                                progress = { state.asrGeneration.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                HorizontalDivider()
                Text("Subtitle Sync Delay: ${Formatters.formatDelayMs(state.subtitleDelayMs)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = state.subtitleDelayMs.toFloat(),
                    onValueChange = { viewModel.updateSubtitleDelay((it / 100f).toLong() * 100L) },
                    valueRange = -10000f..10000f
                )

                val disableActive = !state.subtitlesEnabled
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (disableActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    contentColor = if (disableActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.engineHolder.selectSubtitleTrack(null)
                            showSubtitleSheet = false
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (disableActive) {
                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            if (disableActive) "Disable Subtitles (Active)" else "Disable Subtitles",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (disableActive) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }

                if (downloadedSubtitles.isNotEmpty()) {
                    Text(
                        "Downloaded Subtitles (${downloadedSubtitles.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    downloadedSubtitles.forEach { sub ->
                        val isActive = state.subtitlesEnabled && activeNormUri != null &&
                            SubtitleEngine.normalizeSubtitleKey(sub.localFilePath) == activeNormUri
                        val fileExists = File(sub.localFilePath).exists()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = fileExists) {
                                    viewModel.applyDownloadedSubtitle(sub)
                                    showSubtitleSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isActive) {
                                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sub.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .basicMarquee(iterations = Int.MAX_VALUE)
                                    )
                                    Text(
                                        text = buildString {
                                            append(sub.language.uppercase())
                                            append(" • ")
                                            append(sub.source)
                                            if (isActive) append(" • Active")
                                            if (!fileExists) append(" • File missing")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!fileExists) {
                                            MaterialTheme.colorScheme.error
                                        } else if (isActive) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                IconButton(onClick = { pendingDeleteSubtitle = sub }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete subtitle",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (visibleExternalSubs.isNotEmpty()) {
                    Text(
                        "Local / External Files (${visibleExternalSubs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    visibleExternalSubs.forEach { t ->
                        val isActive = state.subtitlesEnabled && activeNormUri != null &&
                            t.externalUri != null &&
                            SubtitleEngine.normalizeSubtitleKey(t.externalUri!!) == activeNormUri
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isActive) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.engineHolder.selectSubtitleTrack(t)
                                    showSubtitleSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isActive) {
                                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    text = t.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .weight(1f)
                                        .basicMarquee(iterations = Int.MAX_VALUE)
                                )
                            }
                        }
                    }
                }

                if (state.subtitleTracks.isNotEmpty()) {
                    Text(
                        "Embedded Tracks (${state.subtitleTracks.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    state.subtitleTracks.forEach { t ->
                        val isActive = state.subtitlesEnabled &&
                            state.activeExternalSubtitleUri == null &&
                            !state.hasRichAssOverlay &&
                            t.isSelected
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.engineHolder.selectSubtitleTrack(t)
                                    showSubtitleSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isActive) {
                                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    text = t.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (totalSubtitleCount == 0) {
                    Text(
                        "No subtitles loaded for this video yet. Tap Download or Pick File above to add subtitles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    pendingDeleteSubtitle?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete downloaded subtitle?",
            message = "Remove \"${target.fileName}\" from this device?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteDownloadedSubtitle(target)
                pendingDeleteSubtitle = null
            },
            onDismiss = { pendingDeleteSubtitle = null }
        )
    }

    // OpenSubtitles Search Dialog (manual API key entry preserved!)
    if (showSubtitleSearchDialog) {
        var editingApiKey by remember(subSearch.hasApiKey) { mutableStateOf(!subSearch.hasApiKey) }
        AlertDialog(
            onDismissRequest = { showSubtitleSearchDialog = false },
            title = { Text("Download Subtitles (OpenSubtitles)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (editingApiKey) {
                        Text(
                            "Free key: opensubtitles.com → Profile → API Consumers → Create Consumer → copy the API Key (not your password). Stored encrypted in Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it },
                                label = { Text("Consumer API Key") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                viewModel.saveOpenSubtitlesApiKey(apiKeyDraft)
                                if (apiKeyDraft.isNotBlank()) {
                                    apiKeyDraft = ""
                                    editingApiKey = false
                                }
                            }) { Text("Save") }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "API key configured (encrypted)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = { editingApiKey = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                    Text("Change Key", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                                TextButton(
                                    onClick = { viewModel.saveOpenSubtitlesApiKey(""); editingApiKey = true },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Remove", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = subtitleQuery,
                        onValueChange = { subtitleQuery = it },
                        label = { Text("Title (movie or show)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = seasonDraft,
                            onValueChange = { seasonDraft = it.filter(Char::isDigit).take(3) },
                            label = { Text("Season") },
                            placeholder = { Text("e.g. 1") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = episodeDraft,
                            onValueChange = { episodeDraft = it.filter(Char::isDigit).take(3) },
                            label = { Text("Episode") },
                            placeholder = { Text("e.g. 2") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        "Leave Season & Episode blank when searching movies.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = subtitleLang,
                        onValueChange = { subtitleLang = it },
                        label = { Text("Language code (en, hi, es, or all)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.searchSubtitles(
                                query = subtitleQuery,
                                language = subtitleLang,
                                seasonText = seasonDraft,
                                episodeText = episodeDraft
                            )
                        },
                        enabled = !subSearch.isSearching,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (subSearch.isSearching) "Searching…" else "Search Online Subtitles")
                    }
                    subSearch.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    subSearch.message?.let { Text(it, color = Color(0xFF22C55E), style = MaterialTheme.typography.bodySmall) }
                    if (subSearch.isDownloading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    LazyColumn(modifier = Modifier.height(190.dp)) {
                        items(subSearch.results) { item ->
                            val primaryName = item.releaseName.ifBlank { item.fileName }
                            val sanitized = Formatters.sanitizeFileName(item.fileName)
                            val savedMatch = downloadedSubtitles.firstOrNull {
                                it.fileName.equals(sanitized, ignoreCase = true) ||
                                    it.fileName.equals(item.fileName, ignoreCase = true)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (savedMatch != null) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (savedMatch != null) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clickable {
                                        if (savedMatch != null && File(savedMatch.localFilePath).exists()) {
                                            viewModel.applyDownloadedSubtitle(savedMatch)
                                        } else {
                                            viewModel.downloadAndAttachSubtitle(item)
                                        }
                                    }
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        text = primaryName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .basicMarquee(iterations = Int.MAX_VALUE)
                                    )
                                    if (item.fileName.isNotBlank() && item.fileName != primaryName) {
                                        Text(
                                            text = item.fileName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (savedMatch != null) {
                                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .basicMarquee(iterations = Int.MAX_VALUE)
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            append("${item.language.uppercase()} • ${item.format} • ${item.downloadCount} downloads")
                                            if (savedMatch != null) append(" • Saved (tap to apply)")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (savedMatch != null) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubtitleSearchDialog = false }) { Text("Done") } }
        )
    }

    // Audio Sheet (with 200% Software Volume Boost slider!)
    if (showAudioSheet) {
        val audioSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }, sheetState = audioSheetState) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Audio Controls", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mono Audio Downmix")
                    Switch(checked = state.monoAudio, onCheckedChange = viewModel::updateMonoAudio)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Audio-Only Playback")
                    Switch(checked = state.audioOnlyMode, onCheckedChange = { viewModel.engineHolder.toggleAudioOnlyMode() })
                }
                HorizontalDivider()
                Text(
                    "Software Volume Boost: ${state.volumeBoostPercent}%" +
                        if (!state.volumeBoostSupported) " (Not supported on this audio session)" else "",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = state.volumeBoostPercent.toFloat(),
                    onValueChange = { viewModel.engineHolder.setVolumeBoostPercent(it.roundToInt()) },
                    valueRange = 100f..200f,
                    enabled = state.volumeBoostSupported
                )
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
                    HorizontalDivider()
                    Text("Audio Tracks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    state.audioTracks.forEach { t ->
                        TextButton(onClick = { viewModel.engineHolder.selectAudioTrack(t); showAudioSheet = false }) {
                            if (t.isSelected) {
                                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(t.label)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Bookmarks Sheet
    if (showBookmarkSheet) {
        val bookmarkSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showBookmarkSheet = false }, sheetState = bookmarkSheetState) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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

    // HLS Quality Picker Dialog
    if (qualityOptions.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::dismissQualityPicker,
            title = { Text("Select Download Quality") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        state.currentItem?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    qualityOptions.forEach { opt ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.enqueueWithVariant(opt.url) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.enqueueWithVariant(qualityOptions.firstOrNull()?.url) }) {
                    Text("Best Quality")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissQualityPicker) { Text("Cancel") }
            }
        )
    }

    // Stream Download Status Dialog (Pause, Resume, Cancel, Speed/ETA)
    if (showDownloadDialog) {
        val dl = currentDownload
        AlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = {
                Text(
                    when (dl?.status) {
                        DownloadStatus.COMPLETED -> "Saved for Offline Playback"
                        DownloadStatus.PAUSED -> "Download Paused"
                        DownloadStatus.QUEUED -> "Download Queued"
                        DownloadStatus.DOWNLOADING -> "Downloading Video"
                        else -> "Stream Download"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        state.currentItem?.title ?: dl?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    when (dl?.status) {
                        DownloadStatus.DOWNLOADING -> {
                            val speedText = if (dl.speedBytesPerSec > 0L) " • ${Formatters.formatFileSize(dl.speedBytesPerSec)}/s" else ""
                            val etaText = dl.etaSeconds?.let { " • ${Formatters.formatDuration(it * 1000L)} left" }.orEmpty()
                            val detail = when {
                                dl.totalSegments > 0 -> "Segment ${dl.completedSegments}/${dl.totalSegments} • ${Formatters.formatFileSize(dl.downloadedBytes)}$speedText$etaText"
                                dl.totalBytes > 0L -> "${Formatters.formatFileSize(dl.downloadedBytes)} / ${Formatters.formatFileSize(dl.totalBytes)} (${dl.progressPercent ?: 0}%)$speedText$etaText"
                                else -> "Downloaded ${Formatters.formatFileSize(dl.downloadedBytes)}$speedText"
                            }
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val frac = dl.progressFraction
                            if (frac != null) {
                                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            Text(
                                "Paused at ${Formatters.formatFileSize(dl.downloadedBytes)}. Tap Resume to continue.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            dl.progressFraction?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                        }
                        DownloadStatus.QUEUED -> {
                            Text("Waiting to start…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        DownloadStatus.COMPLETED -> {
                            Text(
                                "File: ${dl.fileName} (${Formatters.formatFileSize(dl.downloadedBytes)}). Available offline in Movies/iSmartPlayer and Home → Downloads.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> Unit
                    }
                }
            },
            confirmButton = {
                when (dl?.status) {
                    DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                viewModel.pauseCurrentStreamDownload()
                            }) { Text("Pause") }
                            TextButton(onClick = {
                                viewModel.cancelCurrentStreamDownload()
                                showDownloadDialog = false
                            }) { Text("Cancel", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        TextButton(onClick = {
                            viewModel.resumeCurrentStreamDownload()
                            showDownloadDialog = false
                        }) { Text("Resume") }
                    }
                    DownloadStatus.COMPLETED -> {
                        TextButton(onClick = {
                            viewModel.startCurrentStreamDownload()
                            showDownloadDialog = false
                        }) { Text("Download Again") }
                    }
                    else -> {
                        TextButton(onClick = { showDownloadDialog = false }) { Text("OK") }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDialog = false }) {
                    Text(if (dl?.status == DownloadStatus.DOWNLOADING || dl?.status == DownloadStatus.QUEUED) "Background" else "Close")
                }
            }
        )
    }
}

@Composable
private fun GestureVerticalPill(
    icon: ImageVector,
    fraction: Float,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.78f),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, tint = accentColor, modifier = Modifier.size(20.dp))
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
                        .background(accentColor)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PlayerHeaderPill(text: String, accentColor: Color) {
    Surface(
        color = accentColor.copy(alpha = 0.2f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.5f))
    ) {
        Text(
            text = text,
            color = accentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun PlayerMiniChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
    } else {
        Color.White.copy(alpha = 0.12f)
    }
    val borderColor = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                icon,
                null,
                tint = if (highlighted) Color.White else Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(16.dp)
            )
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
