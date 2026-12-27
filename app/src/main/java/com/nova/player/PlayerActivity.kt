package com.nova.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlin.math.abs

/** The list being played. Held in memory because playlists are too large for an Intent. */
object PlaybackQueue {
    @Volatile var items: List<Channel> = emptyList()
    @Volatile var index = 0
    @Volatile var live = true
}

/**
 * Fullscreen native ExoPlayer.
 * TV: OK shows controls, up/down or CH+/CH- changes channel. Mobile: swipe up/down.
 */
class PlayerActivity : ComponentActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var label: TextView
    private var player: ExoPlayer? = null
    private var position = 0L
    private var triedFallback = false
    private val hideLabel = Runnable { label.visibility = View.GONE }

    private val current get() = PlaybackQueue.items[PlaybackQueue.index]

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PlaybackQueue.items.isEmpty()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        playerView = PlayerView(this)
        playerView.setBackgroundColor(Color.BLACK)
        playerView.controllerAutoShow = false
        playerView.controllerShowTimeoutMs = 4000
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
        playerView.setShowNextButton(false)
        playerView.setShowPreviousButton(false)

        label = TextView(this)
        label.setTextColor(Color.WHITE)
        label.setBackgroundColor(Color.argb(180, 0, 0, 0))
        label.textSize = 20f
        label.setPadding(48, 28, 48, 28)

        val root = FrameLayout(this)
        root.addView(playerView)
        root.addView(label, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        setContentView(root)
        playerView.requestFocus()

        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dy) < 150 || abs(dy) < abs(dx) * 1.5f) return false
                change(if (dy < 0) 1 else -1)
                playerView.post { playerView.hideController() }
                return true
            }
        })
        playerView.setOnTouchListener { _, event ->
            gestures.onTouchEvent(event)
            false
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (playerView.isControllerFullyVisible) playerView.hideController() else finish()
            }
        })
    }

    override fun onStart() {
        super.onStart()
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(PlaylistRepository.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .build()
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = handleError(error)
        })
        player = exo
        playerView.player = exo
        playCurrent()
    }

    override fun onStop() {
        player?.let { position = if (PlaybackQueue.live) 0L else it.currentPosition }
        playerView.player = null
        player?.release()
        player = null
        super.onStop()
    }

    private fun playCurrent() {
        triedFallback = false
        showLabel("${PlaybackQueue.index + 1}  ${current.name}", stay = false)
        start(MediaItem.fromUri(current.url), position)
    }

    private fun start(item: MediaItem, at: Long) {
        val exo = player ?: return
        exo.setMediaItem(item)
        if (at > 0) exo.seekTo(at)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun handleError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player?.seekToDefaultPosition()
            player?.prepare()
            return
        }
        if (!triedFallback) {
            triedFallback = true
            if (current.fallbackUrl.isNotEmpty()) {
                start(MediaItem.fromUri(current.fallbackUrl), position)
                return
            }
            // Some HLS links have no .m3u8 ending.
            if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) {
                val hls = MediaItem.Builder().setUri(current.url).setMimeType(MimeTypes.APPLICATION_M3U8).build()
                start(hls, position)
                return
            }
        }
        showLabel("${current.name}\nCould not play (${error.errorCodeName})", stay = true)
    }

    private fun change(step: Int) {
        PlaybackQueue.index = (PlaybackQueue.index + step).mod(PlaybackQueue.items.size)
        position = 0L
        playCurrent()
    }

    private fun showLabel(text: String, stay: Boolean) {
        label.removeCallbacks(hideLabel)
        label.text = text
        label.visibility = View.VISIBLE
        if (!stay) label.postDelayed(hideLabel, 3500)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        val zapWithArrows = PlaybackQueue.live && !playerView.isControllerFullyVisible
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> 1
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> -1
            KeyEvent.KEYCODE_DPAD_UP -> if (zapWithArrows) 1 else 0
            KeyEvent.KEYCODE_DPAD_DOWN -> if (zapWithArrows) -1 else 0
            else -> 0
        }
        if (step != 0) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) change(step)
            return true
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }
}
