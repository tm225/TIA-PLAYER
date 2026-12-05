package ci.tia.lecteurvideo

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private var savedIndex = -1
    private var savedPos = 0L
    private var savedPlay = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.player_view)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val barId = resources.getIdentifier("exo_progress", "id", packageName)
        if (barId != 0) {
            val bar = playerView.findViewById<View>(barId) as? DefaultTimeBar
            bar?.setPlayedColor(Color.parseColor("#F77F00"))
            bar?.setScrubberColor(Color.parseColor("#FFFFFF"))
            bar?.setBufferedColor(Color.parseColor("#66009E60"))
            bar?.setUnplayedColor(Color.parseColor("#33FFFFFF"))
        }
    }

    override fun onStart() {
        super.onStart()
        startPlayer()
    }

    override fun onResume() {
        super.onResume()
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun startPlayer() {
        val data = intent.data
        val items: List<MediaItem> = if (data != null) {
            listOf(MediaItem.fromUri(data))
        } else {
            Library.items.map { MediaItem.fromUri(it.uri) }
        }
        if (items.isEmpty()) {
            finish()
            return
        }
        val p = ExoPlayer.Builder(this).build()
        if (data != null) {
            p.setMediaItems(items, 0, savedPos)
        } else {
            val start = if (savedIndex >= 0) savedIndex else intent.getIntExtra("index", 0)
            val pos = if (savedIndex >= 0) savedPos else 0L
            p.setMediaItems(items, start.coerceIn(0, items.size - 1), pos)
        }
        p.playWhenReady = savedPlay
        p.prepare()
        playerView.player = p
        player = p
    }

    override fun onStop() {
        super.onStop()
        val p = player
        if (p != null) {
            savedIndex = p.currentMediaItemIndex
            savedPos = p.currentPosition
            savedPlay = p.playWhenReady
            p.release()
        }
        playerView.player = null
        player = null
    }
}
