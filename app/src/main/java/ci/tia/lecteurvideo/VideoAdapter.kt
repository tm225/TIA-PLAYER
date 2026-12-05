package ci.tia.lecteurvideo

import android.graphics.Bitmap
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
import java.util.concurrent.Executors

class VideoAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<VideoAdapter.VH>() {

    private var data: List<VideoItem> = emptyList()
    private val cache = LruCache<Long, Bitmap>(100)
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val dur: TextView = v.findViewById(R.id.dur)
        val title: TextView = v.findViewById(R.id.title)
        val meta: TextView = v.findViewById(R.id.meta)
        var bound: Long = -1L
    }

    fun submit(list: List<VideoItem>) {
        data = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = data.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = data[position]
        h.bound = item.id
        h.title.text = item.name
        h.meta.text = item.folder + "  •  " + fmtSize(item.size)
        h.dur.text = fmtDur(item.durationMs)
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        val cached = cache.get(item.id)
        if (cached != null) {
            h.thumb.setImageBitmap(cached)
        } else {
            h.thumb.setImageDrawable(null)
            val resolver = h.itemView.context.contentResolver
            pool.execute {
                try {
                    val bmp = resolver.loadThumbnail(item.uri, Size(256, 144), null)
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
