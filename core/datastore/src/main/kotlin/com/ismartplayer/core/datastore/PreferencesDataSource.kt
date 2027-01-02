package com.ismartplayer.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.smartPlayerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ismartplayer_settings"
)

data class SmartPlayerPreferences(
    // Player
    val defaultSpeed: Float = 1.0f,
    val defaultAspectRatio: String = "FIT",
    val seekIntervalSeconds: Int = 10,
    val autoResume: Boolean = true,
    val resumeThresholdStartSec: Int = 5,
    val resumeThresholdEndSec: Int = 15,
    val defaultOrientation: String = "AUTO", // AUTO, LANDSCAPE, PORTRAIT, VIDEO
    val controlsTimeoutMs: Long = 3500L,
    val rememberSpeedPerVideo: Boolean = true,
    val tempSpeedBoost: Float = 2.0f,

    // Gestures
    val brightnessGestureEnabled: Boolean = true,
    val volumeGestureEnabled: Boolean = true,
    val seekGestureEnabled: Boolean = true,
    val doubleTapSeekEnabled: Boolean = true,
    val doubleTapCenterPlayPause: Boolean = true,
    val pinchZoomEnabled: Boolean = true,
    val longPressSpeedEnabled: Boolean = true,
    val swipeDownMinimizeEnabled: Boolean = true,
    val gestureSensitivity: Float = 1.0f, // 0.5f .. 2.0f

    // Audio & Equalizer
    val defaultAudioLanguage: String = "en",
    val defaultAudioDelayMs: Long = 0L,
    val backgroundPlaybackEnabled: Boolean = true,
    val monoAudioEnabled: Boolean = false,
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: String = "Normal",
    val equalizerBandLevelsCsv: String = "",
    val bassBoostStrength: Int = 0, // 0..1000
    val virtualizerStrength: Int = 0, // 0..1000

    // Subtitles
    val defaultSubtitleLanguage: String = "en",
    val subtitleFontFamily: String = "SANS_SERIF", // SANS_SERIF, SERIF, MONOSPACE
    val subtitleFontSizeSp: Float = 18f,
    val subtitleTextColor: Long = 0xFFFFFFFFL,
    val subtitleBgColor: Long = 0x66000000L,
    val subtitleOutlineEnabled: Boolean = true,
    val subtitleShadowEnabled: Boolean = true,
    val subtitleBottomPositionFraction: Float = 0.08f,
    val subtitleEncoding: String = "UTF-8",
    val subtitleAutoDetectExternal: Boolean = true,
    val subtitleDelayMs: Long = 0L,
    val asrLanguageSelection: String = "en", // "auto" or language code like "en", "hi", "te"
    val asrBeamWidth: Int = 1, // 1 = fast greedy, 4 = higher accuracy

    // Library
    val showHiddenFolders: Boolean = false,
    val autoGenerateThumbnails: Boolean = true,
    val defaultSortOrder: String = "DATE_ADDED",
    val defaultSortAscending: Boolean = false,
    val videoGridView: Boolean = true,

    // Appearance
    val themeMode: String = "DARK", // DARK, LIGHT, AMOLED, SYSTEM, or concept themes
    val accentPalette: String = "ELECTRIC_VIOLET",
    val dynamicColorsEnabled: Boolean = false,
    val themeEffectsLevel: String = "CINEMATIC", // OFF, SUBTLE, CINEMATIC
    val appLanguage: String = "system",

    // Privacy
    val appLockEnabled: Boolean = false,
    val biometricLockEnabled: Boolean = true,
    val privateAutoLockSeconds: Int = 60,
    val incognitoHistoryEnabled: Boolean = false,

    // Advanced
    val hardwareDecodingEnabled: Boolean = true,
    val decoderFallbackEnabled: Boolean = true,
    val showStatsOverlay: Boolean = false,
    val networkBufferMs: Int = 15000
)

@Singleton
class PreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val DEFAULT_ASPECT_RATIO = stringPreferencesKey("default_aspect_ratio")
        val SEEK_INTERVAL_SECONDS = intPreferencesKey("seek_interval_seconds")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val RESUME_START_SEC = intPreferencesKey("resume_start_sec")
        val RESUME_END_SEC = intPreferencesKey("resume_end_sec")
        val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
        val CONTROLS_TIMEOUT_MS = longPreferencesKey("controls_timeout_ms")
        val REMEMBER_SPEED = booleanPreferencesKey("remember_speed")
        val TEMP_SPEED_BOOST = floatPreferencesKey("temp_speed_boost")

        val BRIGHTNESS_GESTURE = booleanPreferencesKey("brightness_gesture")
        val VOLUME_GESTURE = booleanPreferencesKey("volume_gesture")
        val SEEK_GESTURE = booleanPreferencesKey("seek_gesture")
        val DOUBLE_TAP_SEEK = booleanPreferencesKey("double_tap_seek")
        val DOUBLE_TAP_CENTER = booleanPreferencesKey("double_tap_center")
        val PINCH_ZOOM = booleanPreferencesKey("pinch_zoom")
        val LONG_PRESS_SPEED = booleanPreferencesKey("long_press_speed")
        val SWIPE_DOWN_MINIMIZE = booleanPreferencesKey("swipe_down_minimize")
        val GESTURE_SENSITIVITY = floatPreferencesKey("gesture_sensitivity")

        val DEFAULT_AUDIO_LANG = stringPreferencesKey("default_audio_lang")
        val DEFAULT_AUDIO_DELAY = longPreferencesKey("default_audio_delay")
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        val MONO_AUDIO = booleanPreferencesKey("mono_audio")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost")
        val VIRTUALIZER = intPreferencesKey("virtualizer")

        val DEFAULT_SUB_LANG = stringPreferencesKey("default_sub_lang")
        val SUB_FONT_FAMILY = stringPreferencesKey("sub_font_family")
        val SUB_FONT_SIZE = floatPreferencesKey("sub_font_size")
        val SUB_TEXT_COLOR = longPreferencesKey("sub_text_color")
        val SUB_BG_COLOR = longPreferencesKey("sub_bg_color")
        val SUB_OUTLINE = booleanPreferencesKey("sub_outline")
        val SUB_SHADOW = booleanPreferencesKey("sub_shadow")
        val SUB_POSITION = floatPreferencesKey("sub_position")
        val SUB_ENCODING = stringPreferencesKey("sub_encoding")
        val SUB_AUTO_DETECT = booleanPreferencesKey("sub_auto_detect")
        val SUB_DELAY = longPreferencesKey("sub_delay")
        val ASR_LANGUAGE = stringPreferencesKey("asr_language")
        val ASR_BEAM_WIDTH = intPreferencesKey("asr_beam_width")

        val SHOW_HIDDEN_FOLDERS = booleanPreferencesKey("show_hidden_folders")
        val AUTO_THUMBNAILS = booleanPreferencesKey("auto_thumbnails")
        val DEFAULT_SORT_ORDER = stringPreferencesKey("default_sort_order")
        val DEFAULT_SORT_ASC = booleanPreferencesKey("default_sort_asc")
        val VIDEO_GRID_VIEW = booleanPreferencesKey("video_grid_view")

        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val THEME_EFFECTS_LEVEL = stringPreferencesKey("theme_effects_level")
        val APP_LANGUAGE = stringPreferencesKey("app_language")

        val APP_LOCK = booleanPreferencesKey("app_lock")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val PRIVATE_AUTO_LOCK_SEC = intPreferencesKey("private_auto_lock_sec")
        val INCOGNITO_HISTORY = booleanPreferencesKey("incognito_history")

        val HW_DECODING = booleanPreferencesKey("hw_decoding")
        val DECODER_FALLBACK = booleanPreferencesKey("decoder_fallback")
        val SHOW_STATS = booleanPreferencesKey("show_stats")
        val NETWORK_BUFFER_MS = intPreferencesKey("network_buffer_ms")
    }

    val preferences: Flow<SmartPlayerPreferences> = dataStore.data.map { p ->
        SmartPlayerPreferences(
            defaultSpeed = p[Keys.DEFAULT_SPEED] ?: 1.0f,
            defaultAspectRatio = p[Keys.DEFAULT_ASPECT_RATIO] ?: "FIT",
            seekIntervalSeconds = p[Keys.SEEK_INTERVAL_SECONDS] ?: 10,
            autoResume = p[Keys.AUTO_RESUME] ?: true,
            resumeThresholdStartSec = p[Keys.RESUME_START_SEC] ?: 5,
            resumeThresholdEndSec = p[Keys.RESUME_END_SEC] ?: 15,
            defaultOrientation = p[Keys.DEFAULT_ORIENTATION] ?: "AUTO",
            controlsTimeoutMs = p[Keys.CONTROLS_TIMEOUT_MS] ?: 3500L,
            rememberSpeedPerVideo = p[Keys.REMEMBER_SPEED] ?: true,
            tempSpeedBoost = p[Keys.TEMP_SPEED_BOOST] ?: 2.0f,
            brightnessGestureEnabled = p[Keys.BRIGHTNESS_GESTURE] ?: true,
            volumeGestureEnabled = p[Keys.VOLUME_GESTURE] ?: true,
            seekGestureEnabled = p[Keys.SEEK_GESTURE] ?: true,
            doubleTapSeekEnabled = p[Keys.DOUBLE_TAP_SEEK] ?: true,
            doubleTapCenterPlayPause = p[Keys.DOUBLE_TAP_CENTER] ?: true,
            pinchZoomEnabled = p[Keys.PINCH_ZOOM] ?: true,
            longPressSpeedEnabled = p[Keys.LONG_PRESS_SPEED] ?: true,
            swipeDownMinimizeEnabled = p[Keys.SWIPE_DOWN_MINIMIZE] ?: true,
            gestureSensitivity = p[Keys.GESTURE_SENSITIVITY] ?: 1.0f,
            defaultAudioLanguage = p[Keys.DEFAULT_AUDIO_LANG] ?: "en",
            defaultAudioDelayMs = p[Keys.DEFAULT_AUDIO_DELAY] ?: 0L,
            backgroundPlaybackEnabled = p[Keys.BACKGROUND_PLAYBACK] ?: true,
            monoAudioEnabled = p[Keys.MONO_AUDIO] ?: false,
            equalizerEnabled = p[Keys.EQ_ENABLED] ?: false,
            equalizerPreset = p[Keys.EQ_PRESET] ?: "Normal",
            equalizerBandLevelsCsv = p[Keys.EQ_BANDS_CSV] ?: "",
            bassBoostStrength = p[Keys.BASS_BOOST] ?: 0,
            virtualizerStrength = p[Keys.VIRTUALIZER] ?: 0,
            defaultSubtitleLanguage = p[Keys.DEFAULT_SUB_LANG] ?: "en",
            subtitleFontFamily = p[Keys.SUB_FONT_FAMILY] ?: "SANS_SERIF",
            subtitleFontSizeSp = p[Keys.SUB_FONT_SIZE] ?: 18f,
            subtitleTextColor = p[Keys.SUB_TEXT_COLOR] ?: 0xFFFFFFFFL,
            subtitleBgColor = p[Keys.SUB_BG_COLOR] ?: 0x66000000L,
            subtitleOutlineEnabled = p[Keys.SUB_OUTLINE] ?: true,
            subtitleShadowEnabled = p[Keys.SUB_SHADOW] ?: true,
            subtitleBottomPositionFraction = p[Keys.SUB_POSITION] ?: 0.08f,
            subtitleEncoding = p[Keys.SUB_ENCODING] ?: "UTF-8",
            subtitleAutoDetectExternal = p[Keys.SUB_AUTO_DETECT] ?: true,
            subtitleDelayMs = p[Keys.SUB_DELAY] ?: 0L,
            asrLanguageSelection = p[Keys.ASR_LANGUAGE] ?: "en",
            asrBeamWidth = p[Keys.ASR_BEAM_WIDTH] ?: 1,
            showHiddenFolders = p[Keys.SHOW_HIDDEN_FOLDERS] ?: false,
            autoGenerateThumbnails = p[Keys.AUTO_THUMBNAILS] ?: true,
            defaultSortOrder = p[Keys.DEFAULT_SORT_ORDER] ?: "DATE_ADDED",
            defaultSortAscending = p[Keys.DEFAULT_SORT_ASC] ?: false,
            videoGridView = p[Keys.VIDEO_GRID_VIEW] ?: true,
            themeMode = p[Keys.THEME_MODE] ?: "DARK",
            accentPalette = p[Keys.ACCENT_PALETTE] ?: "ELECTRIC_VIOLET",
            dynamicColorsEnabled = p[Keys.DYNAMIC_COLORS] ?: false,
            themeEffectsLevel = p[Keys.THEME_EFFECTS_LEVEL] ?: "CINEMATIC",
            appLanguage = p[Keys.APP_LANGUAGE] ?: "system",
            appLockEnabled = p[Keys.APP_LOCK] ?: false,
            biometricLockEnabled = p[Keys.BIOMETRIC_LOCK] ?: true,
            privateAutoLockSeconds = p[Keys.PRIVATE_AUTO_LOCK_SEC] ?: 60,
            incognitoHistoryEnabled = p[Keys.INCOGNITO_HISTORY] ?: false,
            hardwareDecodingEnabled = p[Keys.HW_DECODING] ?: true,
            decoderFallbackEnabled = p[Keys.DECODER_FALLBACK] ?: true,
            showStatsOverlay = p[Keys.SHOW_STATS] ?: false,
            networkBufferMs = p[Keys.NETWORK_BUFFER_MS] ?: 15000
        )
    }

    suspend fun update(transform: (SmartPlayerPreferences) -> SmartPlayerPreferences) {
        dataStore.edit { p ->
            val current = SmartPlayerPreferences(
                defaultSpeed = p[Keys.DEFAULT_SPEED] ?: 1.0f,
                defaultAspectRatio = p[Keys.DEFAULT_ASPECT_RATIO] ?: "FIT",
                seekIntervalSeconds = p[Keys.SEEK_INTERVAL_SECONDS] ?: 10,
                autoResume = p[Keys.AUTO_RESUME] ?: true,
                resumeThresholdStartSec = p[Keys.RESUME_START_SEC] ?: 5,
                resumeThresholdEndSec = p[Keys.RESUME_END_SEC] ?: 15,
                defaultOrientation = p[Keys.DEFAULT_ORIENTATION] ?: "AUTO",
                controlsTimeoutMs = p[Keys.CONTROLS_TIMEOUT_MS] ?: 3500L,
                rememberSpeedPerVideo = p[Keys.REMEMBER_SPEED] ?: true,
                tempSpeedBoost = p[Keys.TEMP_SPEED_BOOST] ?: 2.0f,
                brightnessGestureEnabled = p[Keys.BRIGHTNESS_GESTURE] ?: true,
                volumeGestureEnabled = p[Keys.VOLUME_GESTURE] ?: true,
                seekGestureEnabled = p[Keys.SEEK_GESTURE] ?: true,
                doubleTapSeekEnabled = p[Keys.DOUBLE_TAP_SEEK] ?: true,
                doubleTapCenterPlayPause = p[Keys.DOUBLE_TAP_CENTER] ?: true,
                pinchZoomEnabled = p[Keys.PINCH_ZOOM] ?: true,
                longPressSpeedEnabled = p[Keys.LONG_PRESS_SPEED] ?: true,
                swipeDownMinimizeEnabled = p[Keys.SWIPE_DOWN_MINIMIZE] ?: true,
                gestureSensitivity = p[Keys.GESTURE_SENSITIVITY] ?: 1.0f,
                defaultAudioLanguage = p[Keys.DEFAULT_AUDIO_LANG] ?: "en",
                defaultAudioDelayMs = p[Keys.DEFAULT_AUDIO_DELAY] ?: 0L,
                backgroundPlaybackEnabled = p[Keys.BACKGROUND_PLAYBACK] ?: true,
                monoAudioEnabled = p[Keys.MONO_AUDIO] ?: false,
                equalizerEnabled = p[Keys.EQ_ENABLED] ?: false,
                equalizerPreset = p[Keys.EQ_PRESET] ?: "Normal",
                equalizerBandLevelsCsv = p[Keys.EQ_BANDS_CSV] ?: "",
                bassBoostStrength = p[Keys.BASS_BOOST] ?: 0,
                virtualizerStrength = p[Keys.VIRTUALIZER] ?: 0,
                defaultSubtitleLanguage = p[Keys.DEFAULT_SUB_LANG] ?: "en",
                subtitleFontFamily = p[Keys.SUB_FONT_FAMILY] ?: "SANS_SERIF",
                subtitleFontSizeSp = p[Keys.SUB_FONT_SIZE] ?: 18f,
                subtitleTextColor = p[Keys.SUB_TEXT_COLOR] ?: 0xFFFFFFFFL,
                subtitleBgColor = p[Keys.SUB_BG_COLOR] ?: 0x66000000L,
                subtitleOutlineEnabled = p[Keys.SUB_OUTLINE] ?: true,
                subtitleShadowEnabled = p[Keys.SUB_SHADOW] ?: true,
                subtitleBottomPositionFraction = p[Keys.SUB_POSITION] ?: 0.08f,
                subtitleEncoding = p[Keys.SUB_ENCODING] ?: "UTF-8",
                subtitleAutoDetectExternal = p[Keys.SUB_AUTO_DETECT] ?: true,
                subtitleDelayMs = p[Keys.SUB_DELAY] ?: 0L,
                asrLanguageSelection = p[Keys.ASR_LANGUAGE] ?: "en",
                asrBeamWidth = p[Keys.ASR_BEAM_WIDTH] ?: 1,
                showHiddenFolders = p[Keys.SHOW_HIDDEN_FOLDERS] ?: false,
                autoGenerateThumbnails = p[Keys.AUTO_THUMBNAILS] ?: true,
                defaultSortOrder = p[Keys.DEFAULT_SORT_ORDER] ?: "DATE_ADDED",
                defaultSortAscending = p[Keys.DEFAULT_SORT_ASC] ?: false,
                videoGridView = p[Keys.VIDEO_GRID_VIEW] ?: true,
                themeMode = p[Keys.THEME_MODE] ?: "DARK",
                accentPalette = p[Keys.ACCENT_PALETTE] ?: "ELECTRIC_VIOLET",
                dynamicColorsEnabled = p[Keys.DYNAMIC_COLORS] ?: false,
                themeEffectsLevel = p[Keys.THEME_EFFECTS_LEVEL] ?: "CINEMATIC",
                appLanguage = p[Keys.APP_LANGUAGE] ?: "system",
                appLockEnabled = p[Keys.APP_LOCK] ?: false,
                biometricLockEnabled = p[Keys.BIOMETRIC_LOCK] ?: true,
                privateAutoLockSeconds = p[Keys.PRIVATE_AUTO_LOCK_SEC] ?: 60,
                incognitoHistoryEnabled = p[Keys.INCOGNITO_HISTORY] ?: false,
                hardwareDecodingEnabled = p[Keys.HW_DECODING] ?: true,
                decoderFallbackEnabled = p[Keys.DECODER_FALLBACK] ?: true,
                showStatsOverlay = p[Keys.SHOW_STATS] ?: false,
                networkBufferMs = p[Keys.NETWORK_BUFFER_MS] ?: 15000
            )
            val next = transform(current)
            p[Keys.DEFAULT_SPEED] = next.defaultSpeed.coerceIn(0.25f, 4.0f)
            p[Keys.DEFAULT_ASPECT_RATIO] = next.defaultAspectRatio
            p[Keys.SEEK_INTERVAL_SECONDS] = next.seekIntervalSeconds.coerceIn(3, 60)
            p[Keys.AUTO_RESUME] = next.autoResume
            p[Keys.RESUME_START_SEC] = next.resumeThresholdStartSec.coerceIn(0, 60)
            p[Keys.RESUME_END_SEC] = next.resumeThresholdEndSec.coerceIn(0, 120)
            p[Keys.DEFAULT_ORIENTATION] = next.defaultOrientation
            p[Keys.CONTROLS_TIMEOUT_MS] = next.controlsTimeoutMs.coerceIn(1500L, 15000L)
            p[Keys.REMEMBER_SPEED] = next.rememberSpeedPerVideo
            p[Keys.TEMP_SPEED_BOOST] = next.tempSpeedBoost.coerceIn(1.25f, 4.0f)
            p[Keys.BRIGHTNESS_GESTURE] = next.brightnessGestureEnabled
            p[Keys.VOLUME_GESTURE] = next.volumeGestureEnabled
            p[Keys.SEEK_GESTURE] = next.seekGestureEnabled
            p[Keys.DOUBLE_TAP_SEEK] = next.doubleTapSeekEnabled
            p[Keys.DOUBLE_TAP_CENTER] = next.doubleTapCenterPlayPause
            p[Keys.PINCH_ZOOM] = next.pinchZoomEnabled
            p[Keys.LONG_PRESS_SPEED] = next.longPressSpeedEnabled
            p[Keys.SWIPE_DOWN_MINIMIZE] = next.swipeDownMinimizeEnabled
            p[Keys.GESTURE_SENSITIVITY] = next.gestureSensitivity.coerceIn(0.5f, 2.0f)
            p[Keys.DEFAULT_AUDIO_LANG] = next.defaultAudioLanguage
            p[Keys.DEFAULT_AUDIO_DELAY] = next.defaultAudioDelayMs
            p[Keys.BACKGROUND_PLAYBACK] = next.backgroundPlaybackEnabled
            p[Keys.MONO_AUDIO] = next.monoAudioEnabled
            p[Keys.EQ_ENABLED] = next.equalizerEnabled
            p[Keys.EQ_PRESET] = next.equalizerPreset
            p[Keys.EQ_BANDS_CSV] = next.equalizerBandLevelsCsv
            p[Keys.BASS_BOOST] = next.bassBoostStrength.coerceIn(0, 1000)
            p[Keys.VIRTUALIZER] = next.virtualizerStrength.coerceIn(0, 1000)
            p[Keys.DEFAULT_SUB_LANG] = next.defaultSubtitleLanguage
            p[Keys.SUB_FONT_FAMILY] = next.subtitleFontFamily
            p[Keys.SUB_FONT_SIZE] = next.subtitleFontSizeSp.coerceIn(10f, 42f)
            p[Keys.SUB_TEXT_COLOR] = next.subtitleTextColor
            p[Keys.SUB_BG_COLOR] = next.subtitleBgColor
            p[Keys.SUB_OUTLINE] = next.subtitleOutlineEnabled
            p[Keys.SUB_SHADOW] = next.subtitleShadowEnabled
            p[Keys.SUB_POSITION] = next.subtitleBottomPositionFraction.coerceIn(0.02f, 0.45f)
            p[Keys.SUB_ENCODING] = next.subtitleEncoding
            p[Keys.SUB_AUTO_DETECT] = next.subtitleAutoDetectExternal
            p[Keys.SUB_DELAY] = next.subtitleDelayMs
            p[Keys.ASR_LANGUAGE] = next.asrLanguageSelection.trim().ifBlank { "en" }
            p[Keys.ASR_BEAM_WIDTH] = next.asrBeamWidth.coerceIn(1, 4)
            p[Keys.SHOW_HIDDEN_FOLDERS] = next.showHiddenFolders
            p[Keys.AUTO_THUMBNAILS] = next.autoGenerateThumbnails
            p[Keys.DEFAULT_SORT_ORDER] = next.defaultSortOrder
            p[Keys.DEFAULT_SORT_ASC] = next.defaultSortAscending
            p[Keys.VIDEO_GRID_VIEW] = next.videoGridView
            p[Keys.THEME_MODE] = next.themeMode
            p[Keys.ACCENT_PALETTE] = next.accentPalette
            p[Keys.DYNAMIC_COLORS] = next.dynamicColorsEnabled
            p[Keys.THEME_EFFECTS_LEVEL] = next.themeEffectsLevel
            p[Keys.APP_LANGUAGE] = next.appLanguage
            p[Keys.APP_LOCK] = next.appLockEnabled
            p[Keys.BIOMETRIC_LOCK] = next.biometricLockEnabled
            p[Keys.PRIVATE_AUTO_LOCK_SEC] = next.privateAutoLockSeconds.coerceIn(0, 1800)
            p[Keys.INCOGNITO_HISTORY] = next.incognitoHistoryEnabled
            p[Keys.HW_DECODING] = next.hardwareDecodingEnabled
            p[Keys.DECODER_FALLBACK] = next.decoderFallbackEnabled
            p[Keys.SHOW_STATS] = next.showStatsOverlay
            p[Keys.NETWORK_BUFFER_MS] = next.networkBufferMs.coerceIn(3000, 60000)
        }
    }

    suspend fun resetAll() {
        dataStore.edit { it.clear() }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.smartPlayerDataStore
}
