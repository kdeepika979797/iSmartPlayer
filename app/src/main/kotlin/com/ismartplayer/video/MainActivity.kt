package com.ismartplayer.video

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.datastore.PreferencesDataSource
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.core.designsystem.components.MiniPlayerBar
import com.ismartplayer.core.designsystem.theme.AccentPalette
import com.ismartplayer.core.designsystem.theme.AnimatedCinemaBackdrop
import com.ismartplayer.core.designsystem.theme.AppThemeMode
import com.ismartplayer.core.designsystem.theme.ISmartPlayerTheme
import com.ismartplayer.core.designsystem.theme.LivingThemeForegroundOverlay
import com.ismartplayer.core.designsystem.theme.LocalThemeAtmosphere
import com.ismartplayer.core.designsystem.theme.ThemeSwitchWaveOverlay
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.feature.folders.FoldersScreen
import com.ismartplayer.feature.home.HomeScreen
import com.ismartplayer.feature.library.ContinueWatchingScreen
import com.ismartplayer.feature.library.DownloadsScreen
import com.ismartplayer.feature.library.EqualizerScreen
import com.ismartplayer.feature.library.FavoritesScreen
import com.ismartplayer.feature.library.HistoryScreen
import com.ismartplayer.feature.library.PlaylistsScreen
import com.ismartplayer.feature.library.SleepTimerScreen
import com.ismartplayer.feature.library.VideoInfoScreen
import com.ismartplayer.feature.music.MusicPlayerScreen
import com.ismartplayer.feature.music.MusicScreen
import com.ismartplayer.feature.network.NetworkScreen
import com.ismartplayer.feature.player.VideoPlayerScreen
import com.ismartplayer.feature.privatefolder.PrivateFolderScreen
import com.ismartplayer.feature.settings.AboutScreen
import com.ismartplayer.feature.settings.SettingsScreen
import com.ismartplayer.feature.settings.SubtitleSettingsScreen
import com.ismartplayer.feature.videos.VideosScreen
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import dagger.hilt.android.AndroidEntryPoint
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject

object Routes {
    const val HOME = "home"
    const val VIDEOS = "videos"
    const val FOLDERS = "folders"
    const val MUSIC = "music"
    const val SETTINGS = "settings"

    const val VIDEO_PLAYER = "video_player"
    const val MUSIC_PLAYER = "music_player"
    const val PLAYLISTS = "playlists"
    const val FAVORITES = "favorites"
    const val HISTORY = "history"
    const val CONTINUE_WATCHING = "continue_watching"
    const val DOWNLOADS = "downloads"
    const val NETWORK = "network"
    const val PRIVATE_FOLDER = "private_folder"
    const val EQUALIZER = "equalizer"
    const val SLEEP_TIMER = "sleep_timer"
    const val SUBTITLE_SETTINGS = "subtitle_settings"
    const val ABOUT = "about"
    const val VIDEO_INFO = "video_info/{uri}"

    fun videoInfo(uri: String): String = "video_info/${URLEncoder.encode(uri, "UTF-8")}"
}

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val mainTabs = listOf(
    BottomTab(Routes.HOME, "Home", Icons.Rounded.Home),
    BottomTab(Routes.VIDEOS, "Videos", Icons.Rounded.VideoLibrary),
    BottomTab(Routes.FOLDERS, "Folders", Icons.Rounded.Folder),
    BottomTab(Routes.MUSIC, "Music", Icons.Rounded.MusicNote),
    BottomTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
)
private val mainTabRoutes: Set<String> = mainTabs.map { it.route }.toSet()

@UnstableApi
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var preferencesDataSource: PreferencesDataSource
    @Inject lateinit var engineHolder: PlaybackEngineHolder

    private var pendingExternalMedia by mutableStateOf<PlayableItem?>(null)

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* handled gracefully by MediaSessionService */ }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val notifPerms = MediaPermissions.notificationPermissions()
        if (notifPerms.isNotEmpty() && !MediaPermissions.currentState(this).hasNotificationPermission) {
            notificationPermLauncher.launch(notifPerms)
        }

        handleIncomingIntent(intent)

        setContent {
            val prefs by preferencesDataSource.preferences.collectAsStateWithLifecycle(initialValue = SmartPlayerPreferences())
            val windowSizeClass = calculateWindowSizeClass(this)
            val useRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

            val themeMode = runCatching { AppThemeMode.valueOf(prefs.themeMode) }.getOrDefault(AppThemeMode.DARK)
            val accentPalette = runCatching { AccentPalette.valueOf(prefs.accentPalette) }.getOrDefault(AccentPalette.ELECTRIC_VIOLET)

            ISmartPlayerTheme(
                themeMode = themeMode,
                accentPalette = accentPalette,
                dynamicColor = prefs.dynamicColorsEnabled,
                effectsLevel = prefs.themeEffectsLevel
            ) {
                ISmartPlayerAppRoot(
                    engineHolder = engineHolder,
                    useNavigationRail = useRail,
                    initialExternalItem = pendingExternalMedia,
                    onConsumeExternalItem = { pendingExternalMedia = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_STREAM,
                android.net.Uri::class.java
            )
            else -> null
        } ?: return

        val isStream = MediaFormats.isRemoteStreamUri(uri.toString())
        val resolvedName = resolveDisplayName(uri)
        val rawMime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        val normalizedMime = MediaFormats.normalizePlaybackMimeType(
            if (isStream) uri.toString() else resolvedName,
            rawMime
        )
        val isAudio = normalizedMime?.startsWith("audio/") == true || MediaFormats.isAudioFile(resolvedName)
        pendingExternalMedia = PlayableItem(
            id = "ext_${uri.hashCode()}",
            uri = uri.toString(),
            title = resolvedName,
            mediaType = when {
                isStream -> MediaType.STREAM
                isAudio -> MediaType.AUDIO
                else -> MediaType.VIDEO
            },
            mimeType = normalizedMime
        )
    }

    private fun resolveDisplayName(uri: android.net.Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)?.trim()
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "External Media"
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ISmartPlayerAppRoot(
    engineHolder: PlaybackEngineHolder,
    useNavigationRail: Boolean,
    initialExternalItem: PlayableItem?,
    onConsumeExternalItem: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playbackState by engineHolder.uiState.collectAsStateWithLifecycle()

    val showChrome = currentRoute in mainTabRoutes
    val showMiniPlayer = showChrome && playbackState.hasActiveMedia

    LaunchedEffect(initialExternalItem) {
        if (initialExternalItem != null) {
            engineHolder.playItem(initialExternalItem)
            val dest = if (initialExternalItem.mediaType == MediaType.AUDIO) Routes.MUSIC_PLAYER else Routes.VIDEO_PLAYER
            navController.navigate(dest)
            onConsumeExternalItem()
        }
    }

    fun playAndOpen(item: PlayableItem, queue: List<PlayableItem> = listOf(item)) {
        engineHolder.playItem(item, queue)
        val route = if (item.mediaType == MediaType.AUDIO) Routes.MUSIC_PLAYER else Routes.VIDEO_PLAYER
        navController.navigate(route)
    }

    fun selectTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val atmosphere = LocalThemeAtmosphere.current
    val isGlass = atmosphere.mode.isGlassStyle
    val isLightGlass = isGlass && atmosphere.mode.isLightTheme
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val barBgColor = when {
        isLightGlass -> Color.White.copy(alpha = 0.72f)
        isGlass -> Color.White.copy(alpha = 0.10f)
        atmosphere.isConceptTheme -> MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
    }
    AnimatedCinemaBackdrop(enabled = currentRoute != Routes.VIDEO_PLAYER) {
        // Living floating motifs rendered behind interactive TopAppBar icons so icons stay crisp
        if (currentRoute != Routes.VIDEO_PLAYER) {
            LivingThemeForegroundOverlay()
        }
        Scaffold(
            containerColor = Color.Transparent,
            // Inner screens own top status-bar/cutout insets via their TopAppBar; prevent double top gap!
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                AnimatedVisibility(
                    visible = showChrome && !useNavigationRail,
                    enter = slideInVertically { it } + fadeIn(tween(220)),
                    exit = slideOutVertically { it } + fadeOut(tween(180))
                ) {
                    Column {
                        AnimatedVisibility(
                            visible = showMiniPlayer,
                            enter = slideInVertically { it / 2 } + fadeIn(tween(220)),
                            exit = slideOutVertically { it / 2 } + fadeOut(tween(180))
                        ) {
                            MiniPlayerBar(
                                title = playbackState.currentItem?.title.orEmpty(),
                                subtitle = playbackState.currentItem?.subtitle.orEmpty().ifBlank { playbackState.currentItem?.mediaType?.name.orEmpty() },
                                artworkModel = playbackState.currentItem?.artworkUri,
                                isPlaying = playbackState.isPlaying,
                                progressFraction = playbackState.progressFraction,
                                onTogglePlayPause = engineHolder::togglePlayPause,
                                onNext = engineHolder::next,
                                onClose = engineHolder::stopAndClear,
                                onClick = {
                                    val dest = if (playbackState.currentItem?.mediaType == MediaType.AUDIO) Routes.MUSIC_PLAYER else Routes.VIDEO_PLAYER
                                    navController.navigate(dest)
                                }
                            )
                        }
                        // Luminous theme accent / specular glass hairline above frosted NavigationBar
                        if (atmosphere.isConceptTheme) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isGlass) 1.2.dp else 1.5.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            if (isGlass) {
                                                listOf(
                                                    Color.White.copy(alpha = if (isLightGlass) 0.45f else 0.08f),
                                                    Color.White.copy(alpha = if (isLightGlass) 0.92f else 0.62f),
                                                    atmosphere.auraPrimary.copy(alpha = 0.60f),
                                                    Color.White.copy(alpha = if (isLightGlass) 0.45f else 0.12f)
                                                )
                                            } else {
                                                listOf(
                                                    Color.Transparent,
                                                    atmosphere.auraPrimary.copy(alpha = 0.85f),
                                                    atmosphere.auraSecondary.copy(alpha = 0.85f),
                                                    Color.Transparent
                                                )
                                            }
                                        )
                                    )
                            )
                        }
                        NavigationBar(containerColor = barBgColor) {
                            mainTabs.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { selectTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
                if (showChrome && useNavigationRail) {
                    val compactRail = screenHeightDp < 440
                    NavigationRail(
                        containerColor = barBgColor,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            mainTabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { selectTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    alwaysShowLabel = !compactRail
                                )
                            }
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        enterTransition = {
                            fadeIn(tween(240)) +
                                slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 14 } +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(240))
                        },
                        exitTransition = {
                            fadeOut(tween(180)) +
                                slideOutHorizontally(tween(200)) { -it / 16 }
                        },
                        popEnterTransition = {
                            fadeIn(tween(220)) +
                                slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 16 } +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(220))
                        },
                        popExitTransition = {
                            fadeOut(tween(200)) +
                                slideOutHorizontally(tween(220)) { it / 10 } +
                                scaleOut(targetScale = 0.97f, animationSpec = tween(200))
                        }
                    ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            onPlayMedia = ::playAndOpen,
                            onOpenFolder = { selectTab(Routes.FOLDERS) },
                            onOpenMusic = { selectTab(Routes.MUSIC) },
                            onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                            onOpenFavorites = { navController.navigate(Routes.FAVORITES) },
                            onOpenHistory = { navController.navigate(Routes.HISTORY) },
                            onOpenContinueWatching = { navController.navigate(Routes.CONTINUE_WATCHING) },
                            onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                            onOpenNetwork = { navController.navigate(Routes.NETWORK) },
                            onOpenPrivateFolder = { navController.navigate(Routes.PRIVATE_FOLDER) },
                            onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                            onOpenVideoInfo = { uri -> navController.navigate(Routes.videoInfo(uri)) }
                        )
                    }
                    composable(Routes.VIDEOS) {
                        VideosScreen(
                            onPlayMedia = ::playAndOpen,
                            onOpenVideoInfo = { uri -> navController.navigate(Routes.videoInfo(uri)) }
                        )
                    }
                    composable(Routes.FOLDERS) {
                        FoldersScreen(
                            onPlayMedia = ::playAndOpen,
                            onOpenVideoInfo = { uri -> navController.navigate(Routes.videoInfo(uri)) }
                        )
                    }
                    composable(Routes.MUSIC) {
                        MusicScreen(
                            onOpenMusicPlayer = { navController.navigate(Routes.MUSIC_PLAYER) },
                            onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                            onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) }
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                            onOpenSubtitleSettings = { navController.navigate(Routes.SUBTITLE_SETTINGS) },
                            onOpenPrivateFolder = { navController.navigate(Routes.PRIVATE_FOLDER) },
                            onOpenAbout = { navController.navigate(Routes.ABOUT) }
                        )
                    }
                    composable(Routes.VIDEO_PLAYER) {
                        VideoPlayerScreen(
                            onBack = { navController.popBackStack() },
                            onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                            onOpenSubtitleSettings = { navController.navigate(Routes.SUBTITLE_SETTINGS) },
                            onOpenVideoInfo = { uri -> navController.navigate(Routes.videoInfo(uri)) },
                            onOpenSleepTimer = { navController.navigate(Routes.SLEEP_TIMER) }
                        )
                    }
                    composable(Routes.MUSIC_PLAYER) {
                        MusicPlayerScreen(
                            onBack = { navController.popBackStack() },
                            onOpenEqualizer = { navController.navigate(Routes.EQUALIZER) },
                            onOpenSleepTimer = { navController.navigate(Routes.SLEEP_TIMER) }
                        )
                    }
                    composable(Routes.PLAYLISTS) {
                        PlaylistsScreen(onBack = { navController.popBackStack() }, onPlayQueue = ::playAndOpen)
                    }
                    composable(Routes.FAVORITES) {
                        FavoritesScreen(onBack = { navController.popBackStack() }, onPlayMedia = ::playAndOpen)
                    }
                    composable(Routes.HISTORY) {
                        HistoryScreen(onBack = { navController.popBackStack() }, onPlayMedia = ::playAndOpen)
                    }
                    composable(Routes.CONTINUE_WATCHING) {
                        ContinueWatchingScreen(onBack = { navController.popBackStack() }, onPlayMedia = ::playAndOpen)
                    }
                    composable(Routes.DOWNLOADS) {
                        DownloadsScreen(
                            onBack = { navController.popBackStack() },
                            onPlayMedia = ::playAndOpen
                        )
                    }
                    composable(Routes.NETWORK) {
                        NetworkScreen(
                            onBack = { navController.popBackStack() },
                            onPlayStream = { stream -> playAndOpen(stream, listOf(stream)) }
                        )
                    }
                    composable(Routes.PRIVATE_FOLDER) {
                        PrivateFolderScreen(
                            onBack = { navController.popBackStack() },
                            onPlayVaultMedia = { item -> playAndOpen(item, listOf(item)) }
                        )
                    }
                    composable(Routes.EQUALIZER) {
                        EqualizerScreen(onBack = { navController.popBackStack() })
                    }
                    composable(Routes.SLEEP_TIMER) {
                        SleepTimerScreen(onBack = { navController.popBackStack() })
                    }
                    composable(Routes.SUBTITLE_SETTINGS) {
                        SubtitleSettingsScreen(onBack = { navController.popBackStack() })
                    }
                    composable(Routes.ABOUT) {
                        AboutScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = Routes.VIDEO_INFO,
                        arguments = listOf(navArgument("uri") { type = NavType.StringType })
                    ) { entry ->
                        val encoded = entry.arguments?.getString("uri").orEmpty()
                        val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
                        VideoInfoScreen(mediaUri = decoded, onBack = { navController.popBackStack() })
                    }
                    }
                    }
                    AnimatedVisibility(
                        visible = showMiniPlayer && useNavigationRail,
                        enter = slideInVertically { it / 2 } + fadeIn(tween(220)),
                        exit = slideOutVertically { it / 2 } + fadeOut(tween(180))
                    ) {
                        MiniPlayerBar(
                            title = playbackState.currentItem?.title.orEmpty(),
                            subtitle = playbackState.currentItem?.subtitle.orEmpty().ifBlank { playbackState.currentItem?.mediaType?.name.orEmpty() },
                            artworkModel = playbackState.currentItem?.artworkUri,
                            isPlaying = playbackState.isPlaying,
                            progressFraction = playbackState.progressFraction,
                            onTogglePlayPause = engineHolder::togglePlayPause,
                            onNext = engineHolder::next,
                            onClose = engineHolder::stopAndClear,
                            onClick = {
                                val dest = if (playbackState.currentItem?.mediaType == MediaType.AUDIO) Routes.MUSIC_PLAYER else Routes.VIDEO_PLAYER
                                navController.navigate(dest)
                            }
                        )
                    }
                }
            }
        }
        // Energy wave burst whenever switching themes
        ThemeSwitchWaveOverlay(
            themeKey = atmosphere.mode.name,
            primary = atmosphere.auraPrimary,
            secondary = atmosphere.auraSecondary
        )
    }
}
