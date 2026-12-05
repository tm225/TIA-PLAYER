package ci.tia.lecteurvideo

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private var all: List<VideoItem> = emptyList()
    private var shown: List<VideoItem> = emptyList()
    private var folderNames: List<String> = emptyList()
    private var folder: String? = null

    private lateinit var adapter: VideoAdapter
    private lateinit var search: EditText
    private lateinit var spinner: Spinner
    private lateinit var count: TextView
    private lateinit var emptyBox: View
    private lateinit var emptyText: TextView
    private lateinit var grant: Button

    private val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private val askPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                load()
            } else {
                showEmpty("L’accès aux vidéos est nécessaire pour les détecter automatiquement.", true)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        search = findViewById(R.id.search)
        spinner = findViewById(R.id.folders)
        count = findViewById(R.id.count)
        emptyBox = findViewById(R.id.emptyBox)
        emptyText = findViewById(R.id.emptyText)
        grant = findViewById(R.id.grant)

        adapter = VideoAdapter { pos -> openPlayer(pos) }
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        grant.setOnClickListener { askPermission.launch(permission) }
        findViewById<TextView>(R.id.refresh).setOnClickListener { check() }
        search.doAfterTextChanged { applyFilter() }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                folder = if (position <= 0 || position > folderNames.size) null else folderNames[position - 1]
                applyFilter()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                folder = null
            }
        }

        check()
    }

    private fun check() {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            load()
        } else {
            showEmpty("Autorisez l’accès pour détecter automatiquement toutes les vidéos de votre téléphone.", true)
            askPermission.launch(permission)
        }
    }

    private fun load() {
        showEmpty("Détection des vidéos en cours…", false)
        Thread {
            val found = query()
            runOnUiThread {
                all = found
                folderNames = found.map { it.folder }.distinct().sorted()
                val labels = listOf("Tous les dossiers") + folderNames
                val ad = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
                ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                folder = null
                spinner.adapter = ad
                applyFilter()
            }
        }.start()
    }

    private fun query(): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        try {
            contentResolver.query(base, projection, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val iBucket = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    out.add(
                        VideoItem(
                            id,
                            ContentUris.withAppendedId(base, id),
                            c.getString(iName) ?: "Vidéo",
                            c.getString(iBucket) ?: "Autres",
                            c.getLong(iDur),
                            c.getLong(iSize)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // liste partielle ou vide
        }
        return out
    }

    private fun applyFilter() {
        val q = search.text.toString().trim().lowercase()
        shown = all.filter { v ->
            (folder == null || v.folder == folder) && (q.isEmpty() || v.name.lowercase().contains(q))
        }
        Library.items = shown
        adapter.submit(shown)
        count.text = if (all.isEmpty()) "" else shown.size.toString() + " vidéo(s) détectée(s)"
        if (shown.isEmpty()) {
            val msg = if (all.isEmpty()) "Aucune vidéo trouvée sur le téléphone." else "Aucun résultat."
            showEmpty(msg, false)
        } else {
            emptyBox.visibility = View.GONE
        }
    }

    private fun showEmpty(msg: String, withButton: Boolean) {
        emptyText.text = msg
        grant.visibility = if (withButton) View.VISIBLE else View.GONE
        emptyBox.visibility = View.VISIBLE
    }

    private fun openPlayer(pos: Int) {
        val i = Intent(this, PlayerActivity::class.java)
        i.putExtra("index", pos)
        startActivity(i)
    }
}
