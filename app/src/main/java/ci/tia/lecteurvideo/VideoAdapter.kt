package ci.tia.lecteurvideo

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors

class VideoAdapter(private val onOpen: (Int) -> Unit) : RecyclerView.Adapter<VideoAdapter.VH>() {

    var onSelectionChanged: (() -> Unit)? = null
    var mode: Int = 0 // 0 liste, 1 compacte, 2 grille

    private var data: List<VideoItem> = emptyList()
    private val selected = LinkedHashSet<Long>()
    private val cache = LruCache<Long, Bitmap>(100)
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val dur: TextView = v.findViewById(R.id.dur)
        val check: TextView = v.findViewById(R.id.check)
        val title: TextView = v.findViewById(R.id.title)
        val meta: TextView = v.findViewById(R.id.meta)
        var bound: Long = -1L
    }

    fun submit(list: List<VideoItem>) {
        data = list
        val ids = list.map { it.id }.toSet()
        selected.retainAll(ids)
        notifyDataSetChanged()
    }

    fun count(): Int = selected.size

    fun selectedItems(): List<VideoItem> = data.filter { selected.contains(it.id) }

    fun selectAll() {
        for (d in data) selected.add(d.id)
        notifyDataSetChanged()
        onSelectionChanged?.invoke()
    }

    fun clearSelection() {
        if (selected.isEmpty()) return
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged?.invoke()
    }

    private fun toggle(pos: Int) {
        val id = data[pos].id
        if (!selected.remove(id)) selected.add(id)
        notifyItemChanged(pos)
        onSelectionChanged?.invoke()
    }

    override fun getItemViewType(position: Int): Int = mode

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val layout = when (viewType) {
            1 -> R.layout.item_video_compact
            2 -> R.layout.item_video_grid
            else -> R.layout.item_video
        }
        return VH(LayoutInflater.from(parent.context).inflate(layout, parent, false))
    }

    override fun getItemCount(): Int = data.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = data[position]
        val isSel = selected.contains(item.id)
        h.bound = item.id
        h.title.text = item.name
        h.meta.text = item.folder + "  •  " + fmtSize(item.size)
        h.dur.text = fmtDur(item.durationMs)
        h.dur.visibility = if (item.durationMs > 0) View.VISIBLE else View.GONE
        h.check.visibility = if (isSel) View.VISIBLE else View.GONE
        h.itemView.setBackgroundResource(if (isSel) R.drawable.bg_card_sel else R.drawable.bg_card)
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) {
                if (selected.isNotEmpty()) toggle(p) else onOpen(p)
            }
        }
        h.itemView.setOnLongClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) toggle(p)
            true
        }
        val cached = cache.get(item.id)
        if (cached != null) {
            h.thumb.setImageBitmap(cached)
        } else {
            h.thumb.setImageDrawable(null)
            val resolver = h.itemView.context.contentResolver
            pool.execute {
                try {
                    val bmp = if (item.uri.scheme == "file") {
                        ThumbnailUtils.createVideoThumbnail(File(item.uri.path ?: ""), Size(256, 144), null)
                    } else {
                        resolver.loadThumbnail(item.uri, Size(256, 144), null)
                    }
                    cache.put(item.id, bmp)
                    main.post {
                        if (h.bound == item.id) h.thumb.setImageBitmap(bmp)
                    }
                } catch (e: Exception) {
                    // pas d'aperçu pour ce fichier
                }
            }
        }
    }
}
