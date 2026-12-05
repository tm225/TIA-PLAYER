package ci.tia.lecteurvideo

import android.net.Uri

class VideoItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val folder: String,
    val durationMs: Long,
    val size: Long
)

object Library {
    var items: List<VideoItem> = emptyList()
}

fun fmtDur(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, r) else String.format("%d:%02d", m, r)
}

fun fmtSize(b: Long): String = when {
    b >= 1_000_000_000L -> String.format("%.1f Go", b / 1e9)
    b >= 1_000_000L -> String.format("%.0f Mo", b / 1e6)
    else -> String.format("%.0f Ko", b / 1e3)
}
