package ci.tia.lecteurvideo

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private var all: List<VideoItem> = emptyList()
    private var shown: List<VideoItem> = emptyList()
    private var folderNames: List<String> = emptyList()
    private var folder: String? = null
    private var appliedSig = ""
    private var appliedTheme = ""

    private lateinit var adapter: VideoAdapter
    private lateinit var list: RecyclerView
    private lateinit var search: EditText
    private lateinit var spinner: Spinner
    private lateinit var count: TextView
    private lateinit var emptyBox: View
    private lateinit var emptyText: TextView
    private lateinit var grant: Button
    private lateinit var headerNormal: View
    private lateinit var selBar: View
    private lateinit var selCount: TextView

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

    private val deleteLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            if (r.resultCode == RESULT_OK) toast("Vidéos supprimées de la bibliothèque.")
            load()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        appliedSig = Prefs.signature(this)
        appliedTheme = Prefs.str(this, "theme", "ivoire")

        list = findViewById(R.id.list)
        search = findViewById(R.id.search)
        spinner = findViewById(R.id.folders)
        count = findViewById(R.id.count)
        emptyBox = findViewById(R.id.emptyBox)
        emptyText = findViewById(R.id.emptyText)
        grant = findViewById(R.id.grant)
        headerNormal = findViewById(R.id.headerNormal)
        selBar = findViewById(R.id.selBar)
        selCount = findViewById(R.id.selCount)

        adapter = VideoAdapter { pos -> openPlayer(pos) }
        adapter.onSelectionChanged = { updateSelection() }
        applyMode()

        grant.setOnClickListener { askPermission.launch(permission) }
        findViewById<TextView>(R.id.menuBtn).setOnClickListener { showMenu(it) }
        findViewById<TextView>(R.id.selAll).setOnClickListener { adapter.selectAll() }
        findViewById<TextView>(R.id.selCancel).setOnClickListener { adapter.clearSelection() }
        findViewById<TextView>(R.id.selDel).setOnClickListener { deleteSelected() }
        findViewById<TextView>(R.id.selVault).setOnClickListener { moveToVault() }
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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (adapter.count() > 0) {
                    adapter.clearSelection()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        check()
    }

    override fun onResume() {
        super.onResume()
        refreshPrefs()
    }

    private fun refreshPrefs() {
        val sig = Prefs.signature(this)
        if (sig != appliedSig) {
            if (Prefs.str(this, "theme", "ivoire") != appliedTheme) {
                recreate()
            } else {
                appliedSig = sig
                applyMode()
                applyFilter()
            }
        }
    }

    private fun applyMode() {
        val m = when (Prefs.str(this, "view", "liste")) {
            "compact" -> 1
            "grille" -> 2
            else -> 0
        }
        adapter.mode = m
        val dp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        list.layoutManager = if (m == 2) {
            GridLayoutManager(this, maxOf(2, (dp / 170f).toInt()))
        } else {
            LinearLayoutManager(this)
        }
        list.adapter = adapter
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
        val minMs = (Prefs.str(this, "mindur", "0").toLongOrNull() ?: 0L) * 1000L
        var base = all.filter { v ->
            (folder == null || v.folder == folder) &&
                (q.isEmpty() || v.name.lowercase().contains(q)) &&
                v.durationMs >= minMs
        }
        base = when (Prefs.str(this, "sort", "date")) {
            "nom" -> base.sortedBy { it.name.lowercase() }
            "duree" -> base.sortedByDescending { it.durationMs }
            "taille" -> base.sortedByDescending { it.size }
            else -> base
        }
        shown = base
        Library.items = shown
        adapter.submit(shown)
        updateSelection()
        count.text = if (all.isEmpty()) "" else shown.size.toString() + " vidéo(s) détectée(s)"
        if (shown.isEmpty()) {
            val msg = if (all.isEmpty()) "Aucune vidéo trouvée sur le téléphone." else "Aucun résultat."
            showEmpty(msg, false)
        } else {
            emptyBox.visibility = View.GONE
        }
    }

    private fun updateSelection() {
        val n = adapter.count()
        selBar.visibility = if (n > 0) View.VISIBLE else View.GONE
        headerNormal.visibility = if (n > 0) View.GONE else View.VISIBLE
        selCount.text = n.toString() + " sélectionnée(s)"
    }

    private fun showEmpty(msg: String, withButton: Boolean) {
        emptyText.text = msg
        grant.visibility = if (withButton) View.VISIBLE else View.GONE
        emptyBox.visibility = View.VISIBLE
    }

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "Paramètres")
        m.menu.add(0, 2, 1, "Coffre codé")
        m.menu.add(0, 3, 2, "Thème")
        m.menu.add(0, 4, 3, "Mode d’affichage")
        m.menu.add(0, 5, 4, "Trier par")
        m.menu.add(0, 6, 5, "Tout sélectionner")
        m.menu.add(0, 7, 6, "Actualiser")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> startActivity(Intent(this, SettingsActivity::class.java))
                2 -> startActivity(Intent(this, VaultActivity::class.java))
                3 -> choose("theme", "Choisir un thème", R.array.theme_names, R.array.theme_values)
                4 -> choose("view", "Mode d’affichage", R.array.view_names, R.array.view_values)
                5 -> choose("sort", "Trier par", R.array.sort_names, R.array.sort_values)
                6 -> adapter.selectAll()
                7 -> check()
            }
            true
        }
        m.show()
    }

    private fun choose(key: String, title: String, names: Int, values: Int) {
        val n = resources.getStringArray(names)
        val v = resources.getStringArray(values)
        val cur = v.indexOf(Prefs.str(this, key, v[0]))
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(n, cur) { d, which ->
                Prefs.sp(this).edit().putString(key, v[which]).apply()
                d.dismiss()
                refreshPrefs()
            }
            .show()
    }

    private fun deleteSelected() {
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) return
        adapter.clearSelection()
        requestDelete(sel.map { it.uri })
    }

    private fun requestDelete(uris: List<Uri>) {
        try {
            val pi = MediaStore.createDeleteRequest(contentResolver, uris)
            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } catch (e: Exception) {
            toast("Suppression impossible.")
            load()
        }
    }

    private fun moveToVault() {
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) return
        if (!Vault.hasCode(this)) {
            toast("Créez d’abord votre code dans le coffre.")
            startActivity(Intent(this, VaultActivity::class.java))
            return
        }
        val dlg = AlertDialog.Builder(this).setMessage("Déplacement vers le coffre…").setCancelable(false).show()
        Thread {
            val done = ArrayList<Uri>()
            for (item in sel) {
                try {
                    Vault.importVideo(this, item)
                    done.add(item.uri)
                } catch (e: Exception) {
                    // on passe à la suivante
                }
            }
            runOnUiThread {
                dlg.dismiss()
                if (done.isEmpty()) {
                    toast("Impossible de copier les vidéos.")
                } else {
                    adapter.clearSelection()
                    toast("Copiées dans le coffre. Confirmez la suppression des originaux.")
                    requestDelete(done)
                }
            }
        }.start()
    }

    private fun openPlayer(pos: Int) {
        Library.items = shown
        val i = Intent(this, PlayerActivity::class.java)
        i.putExtra("index", pos)
        startActivity(i)
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    }
}
