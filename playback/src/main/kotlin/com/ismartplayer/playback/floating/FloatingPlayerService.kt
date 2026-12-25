package com.ismartplayer.playback.floating

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Draggable floating popup video player overlay service (Android SYSTEM_ALERT_WINDOW).
 * Launches seamlessly from the video player when user taps Floating Player.
 */
@UnstableApi
@AndroidEntryPoint
class FloatingPlayerService : Service() {

    @Inject lateinit var engineHolder: PlaybackEngineHolder

    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var videoSurface: SurfaceView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!MediaPermissions.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val player = engineHolder.playerFlow.value ?: run {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val widthPx = (260 * density).toInt()
        val heightPx = (148 * density).toInt()

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (120 * density).toInt()
        }

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = 14 * density
            }
            clipToOutline = true
        }

        val surface = SurfaceView(this).also { videoSurface = it }
        container.addView(surface, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        player.setVideoSurfaceView(surface)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(140, 10, 12, 18))
            setPadding((8 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
        }
        val titleView = TextView(this).apply {
            text = engineHolder.uiState.value.currentItem?.title ?: "iSmartPlayer"
            setTextColor(Color.WHITE)
            textSize = 11f
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val playPauseBtn = ImageButton(this).apply {
            setImageResource(
                if (player.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(Color.WHITE)
            setOnClickListener {
                engineHolder.togglePlayPause()
                setImageResource(
                    if (engineHolder.playerFlow.value?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )
            }
        }
        val expandBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_crop)
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(Color.WHITE)
            setOnClickListener {
                packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    startActivity(this)
                }
                stopSelf()
            }
        }
        val closeBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(Color.WHITE)
            setOnClickListener { stopSelf() }
        }
        topBar.addView(titleView)
        topBar.addView(playPauseBtn)
        topBar.addView(expandBtn)
        topBar.addView(closeBtn)

        container.addView(
            topBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = event.rawX; touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    windowManager?.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        rootView = container
        windowManager?.addView(container, params)
    }

    override fun onDestroy() {
        videoSurface?.let { s -> engineHolder.playerFlow.value?.clearVideoSurfaceView(s) }
        rootView?.let { v -> runCatching { windowManager?.removeView(v) } }
        rootView = null
        videoSurface = null
        super.onDestroy()
    }
}
