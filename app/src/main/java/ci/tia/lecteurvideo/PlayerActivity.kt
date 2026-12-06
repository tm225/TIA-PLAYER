package ci.tia.lecteurvideo

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var pv: PlayerView
    private lateinit var topBar: View
    private lateinit var vTitle: TextView
    private lateinit var btnSpeed: TextView
    private lateinit var btnResize: TextView
    private lateinit var indicator: TextView

    private var savedIndex = -1
    private var savedPos = 0L
    private var savedPlay = true
    private var uriList: List<Uri> = emptyList()
    private var names: List<String> = emptyList()

    private val ui = Handler(Looper.getMainLooper())
    private val hideBar = Runnable { topBar.visibility = View.GONE }
    private val hideInd = Runnable { indicator.visibility = View.GONE }

    private var fullscreen = true
    private var gestures = true
    private var volAcc = 0f

    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_FILL,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    )
    private val resizeNames = arrayOf("Ajuster", "Remplir", "Zoom")
    private var resizeIdx = 0
    private val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private var speedIdx = 2

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        pv = findViewById(R.id.player_view)
        topBar = findViewById(R.id.topBar)
        vTitle = findViewById(R.id.vTitle)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnResize = findViewById(R.id.btnResize)
        indicator = findViewById(R.id.indicator)

        if (Prefs.bool(this, "keepon", true)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        gestures = Prefs.bool(this, "gestures", true)
        fullscreen = Prefs.bool(this, "fullstart", true)
        requestedOrientation = when (Prefs.str(this, "orientation", "auto")) {
            "paysage" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
        resizeIdx = when (Prefs.str(this, "resize", "fit")) {
            "fill" -> 1
            "zoom" -> 2
            else -> 0
        }
        pv.resizeMode = resizeModes[resizeIdx]
        btnResize.text = resizeNames[resizeIdx]
        pv.controllerShowTimeoutMs = 4000
        pv.subtitleView?.setFractionalTextSize(Prefs.str(this, "subsize", "0.0533").toFloatOrNull() ?: 0.0533f)

        val barId = resources.getIdentifier("exo_progress", "id", packageName)
        if (barId != 0) {
            val bar = pv.findViewById<View>(barId) as? DefaultTimeBar
            bar?.setPlayedColor(Color.parseColor("#F77F00"))
            bar?.setScrubberColor(Color.parseColor("#FFFFFF"))
            bar?.setBufferedColor(Color.parseColor("#66009E60"))
            bar?.setUnplayedColor(Color.parseColor("#33FFFFFF"))
        }

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }
        btnSpeed.setOnClickListener {
            speedIdx = (speedIdx + 1) % speeds.size
            player?.setPlaybackSpeed(speeds[speedIdx])
            btnSpeed.text = fmtSpeed(speeds[speedIdx])
            keepBar()
        }
        btnResize.setOnClickListener {
            resizeIdx = (resizeIdx + 1) % resizeModes.size
            pv.resizeMode = resizeModes[resizeIdx]
            btnResize.text = resizeNames[resizeIdx]
            keepBar()
        }
        findViewById<TextView>(R.id.btnRotate).setOnClickListener {
            requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            keepBar()
        }
        findViewById<TextView>(R.id.btnFull).setOnClickListener {
            fullscreen = !fullscreen
            applyBars()
            keepBar()
        }

        setupGestures()
    }

    private fun fmtSpeed(f: Float): String = f.toString().removeSuffix(".0") + "×"

    private fun keepBar() {
        ui.removeCallbacks(hideBar)
        ui.postDelayed(hideBar, 4000L)
    }

    private fun setupGestures() {
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                toggleControls()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!gestures) return true
                val p = player ?: return true
                val w = pv.width.toFloat()
                if (e.x < w / 3f) {
                    p.seekBack()
                    show("⏪")
                } else if (e.x > w * 2f / 3f) {
                    p.seekForward()
                    show("⏩")
                } else if (p.isPlaying) {
                    p.pause()
                } else {
                    p.play()
                }
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (!gestures || e1 == null) return false
                if (abs(distanceY) < abs(distanceX)) return false
                val frac = distanceY / pv.height.toFloat()
                if (e1.x < pv.width / 2f) changeBrightness(frac * 1.2f) else changeVolume(frac)
                return true
            }
        })
        pv.setOnTouchListener { _, ev ->
            gd.onTouchEvent(ev)
            true
        }
    }

    private fun toggleControls() {
        if (pv.isControllerFullyVisible) {
            pv.hideController()
            topBar.visibility = View.GONE
        } else {
            pv.showController()
            topBar.visibility = View.VISIBLE
            keepBar()
        }
    }

    private fun show(text: String) {
        indicator.text = text
        indicator.visibility = View.VISIBLE
        ui.removeCallbacks(hideInd)
        ui.postDelayed(hideInd, 800L)
    }

    private fun changeBrightness(frac: Float) {
        val lp = window.attributes
        val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
        lp.screenBrightness = (cur + frac).coerceIn(0.02f, 1f)
        window.attributes = lp
        show("Luminosité " + (lp.screenBrightness * 100f).toInt() + " %")
    }

    private fun changeVolume(frac: Float) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volAcc += frac * max * 1.5f
        val step = volAcc.toInt()
        if (step != 0) {
            volAcc -= step.toFloat()
            val v = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + step).coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
            show("Volume " + (v * 100 / max) + " %")
        }
    }

    private fun applyBars() {
        WindowCompat.setDecorFitsSystemWindows(window, !fullscreen)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (fullscreen) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStart() {
        super.onStart()
        startPlayer()
    }

    override fun onResume() {
        super.onResume()
        applyBars()
    }

    private fun posKey(u: Uri): String = "pos_" + u.toString().hashCode()

    private fun startPlayer() {
        val data = intent.data
        if (data != null) {
            uriList = listOf(data)
            names = listOf(data.lastPathSegment ?: "Vidéo")
        } else {
            uriList = Library.items.map { it.uri }
            names = Library.items.map { it.name }
        }
        if (uriList.isEmpty()) {
            finish()
            return
        }
        val inc = (Prefs.str(this, "seek", "10").toLongOrNull() ?: 10L) * 1000L
        val p = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(inc)
            .setSeekForwardIncrementMs(inc)
            .setHandleAudioBecomingNoisy(Prefs.bool(this, "noisy", true))
            .setAudioAttributes(AudioAttributes.DEFAULT, Prefs.bool(this, "focus", true))
            .build()
        p.setMediaItems(uriList.map { MediaItem.fromUri(it) })

        val first = savedIndex < 0
        val startRaw = if (first) (if (data != null) 0 else intent.getIntExtra("index", 0)) else savedIndex
        val start = startRaw.coerceIn(0, uriList.size - 1)
        var pos = if (first) 0L else savedPos
        if (first && Prefs.bool(this, "resume", true)) {
            val s = Prefs.sp(this).getLong(posKey(uriList[start]), 0L)
            if (s > 5000L) pos = s
        }
        p.seekTo(start, pos)

        p.repeatMode = when (Prefs.str(this, "repeat", "off")) {
            "one" -> Player.REPEAT_MODE_ONE
            "all" -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        p.setPauseAtEndOfMediaItems(!Prefs.bool(this, "autonext", true))

        val sp0 = Prefs.str(this, "speed", "1.0").toFloatOrNull() ?: 1f
        p.setPlaybackSpeed(sp0)
        var best = 2
        for (k in speeds.indices) {
            if (abs(speeds[k] - sp0) < abs(speeds[best] - sp0)) best = k
        }
        speedIdx = best
        btnSpeed.text = fmtSpeed(sp0)

        vTitle.text = names[start]
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val i = p.currentMediaItemIndex
                if (i in names.indices) vTitle.text = names[i]
            }
        })

        p.playWhenReady = if (first) Prefs.bool(this, "autoplay", true) else savedPlay
        p.prepare()
        pv.player = p
        player = p
    }

    override fun onStop() {
        super.onStop()
        val p = player
        if (p != null) {
            val i = p.currentMediaItemIndex
            val d = p.duration
            val pos = p.currentPosition
            savedIndex = i
            savedPos = pos
            savedPlay = p.playWhenReady
            if (i in uriList.indices) {
                val e = Prefs.sp(this).edit()
                val k = posKey(uriList[i])
                if (pos > 5000L && d > 0L && pos < d - 5000L) e.putLong(k, pos) else e.remove(k)
                e.apply()
            }
            p.release()
        }
        pv.player = null
        player = null
    }
}
