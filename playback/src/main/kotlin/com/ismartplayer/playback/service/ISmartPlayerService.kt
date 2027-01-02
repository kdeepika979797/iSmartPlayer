package com.ismartplayer.playback.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import com.ismartplayer.core.datastore.PreferencesDataSource
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.core.security.KeystoreCryptoEngine
import com.ismartplayer.domain.repository.NetworkRepository
import com.ismartplayer.domain.repository.PrivateFolderRepository
import com.ismartplayer.playback.audio.AudioDelayAndMonoProcessor
import com.ismartplayer.playback.audio.AudioEffectsManager
import com.ismartplayer.playback.audio.LiveCaptionAudioTapProcessor
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import com.ismartplayer.playback.datasource.CompositeDataSourceFactory
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Production AndroidX MediaSessionService powering background video/music playback,
 * lock-screen controls, Bluetooth/headset media buttons, audio focus, notifications,
 * and universal FFmpeg fallback decoding via NextLib (AC3, EAC3, DTS, TrueHD, ALAC, FLAC,
 * Vorbis, Opus, AMR, WMA/MLP, H.264, HEVC, VP8, VP9, AV1).
 */
@UnstableApi
@AndroidEntryPoint
class ISmartPlayerService : MediaSessionService() {

    @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var preferencesDataSource: PreferencesDataSource
    @Inject lateinit var privateFolderRepository: PrivateFolderRepository
    @Inject lateinit var cryptoEngine: KeystoreCryptoEngine
    @Inject lateinit var networkRepository: NetworkRepository
    @Inject lateinit var audioEffectsManager: AudioEffectsManager
    @Inject lateinit var engineHolder: PlaybackEngineHolder

    private var mediaSession: MediaSession? = null
    private val audioProcessor = AudioDelayAndMonoProcessor()
    private val liveCaptionTap = LiveCaptionAudioTapProcessor()

    override fun onCreate() {
        super.onCreate()
        val prefs = runBlocking { preferencesDataSource.preferences.first() }
        val player = buildExoPlayer(prefs, preferSoftware = !prefs.hardwareDecodingEnabled)

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionPendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val sessionBuilder = MediaSession.Builder(this, player)
        sessionPendingIntent?.let { sessionBuilder.setSessionActivity(it) }
        mediaSession = sessionBuilder.build()

        engineHolder.registerDecoderRebuilder { preferSoftware ->
            rebuildPlayer(preferSoftware)
        }
        engineHolder.attachPlayer(player, audioProcessor, liveCaptionTap)
    }

    private fun buildExoPlayer(prefs: SmartPlayerPreferences, preferSoftware: Boolean): ExoPlayer {
        val renderersFactory = object : NextRenderersFactory(this@ISmartPlayerService) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(audioProcessor, liveCaptionTap))
                    .build()
            }
        }.apply {
            setEnableDecoderFallback(prefs.decoderFallbackEnabled || preferSoftware)
            setExtensionRendererMode(
                if (preferSoftware) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                }
            )
        }

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorMode(TsExtractor.MODE_MULTI_PMT)
            .setTsExtractorTimestampSearchBytes(TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 3)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS or
                    DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS
            )

        val dataSourceFactory = CompositeDataSourceFactory(
            context = this,
            okHttpClient = okHttpClient,
            privateFolderRepository = privateFolderRepository,
            cryptoEngine = cryptoEngine,
            networkRepository = networkRepository
        )

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                prefs.networkBufferMs.coerceAtLeast(3000),
                (prefs.networkBufferMs * 3).coerceAtMost(90000),
                1200,
                2500
            )
            .setBackBuffer(15_000, /* retainBackBufferFromKeyframe = */ true)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val trackSelector = DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguage(prefs.defaultAudioLanguage)
                    .setPreferredTextLanguage(prefs.defaultSubtitleLanguage)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
            )
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        audioProcessor.monoEnabled = prefs.monoAudioEnabled
        audioProcessor.delayMs = prefs.defaultAudioDelayMs

        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    private fun rebuildPlayer(preferSoftware: Boolean): ExoPlayer {
        val prefs = runBlocking { preferencesDataSource.preferences.first() }
        val session = mediaSession ?: return buildExoPlayer(prefs, preferSoftware)
        val oldPlayer = session.player
        val newPlayer = buildExoPlayer(prefs, preferSoftware)
        session.setPlayer(newPlayer)
        oldPlayer.release()
        return newPlayer
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        engineHolder.registerDecoderRebuilder(null)
        engineHolder.detachPlayer()
        audioEffectsManager.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
