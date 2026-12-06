package ci.tia.lecteurvideo

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class VaultActivity : AppCompatActivity() {

    private lateinit var lockBox: View
    private lateinit var contentBox: View
    private lateinit var info: TextView
    private lateinit var pin: EditText
    private lateinit var fingerBtn: Button
    private lateinit var empty: TextView
    private lateinit var selInfo: TextView
    private lateinit var adapter: VideoAdapter

    private var items: List<VideoItem> = emptyList()
    private var firstCode: String? = null
    private var changing = false
    private var fails = 0
    private var lockedUntil = 0L
    private var goingToPlayer = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_vault)

        lockBox = findViewById(R.id.lockBox)
        contentBox = findViewById(R.id.contentBox)
        info = findViewById(R.id.info)
        pin = findViewById(R.id.pin)
        fingerBtn = findViewById(R.id.finger)
        empty = findViewById(R.id.empty)
        selInfo = findViewById(R.id.selInfo)

        adapter = VideoAdapter { pos -> play(pos) }
        adapter.onSelectionChanged = {
            val n = adapter.count()
            selInfo.text = if (n > 0) n.toString() + " sélectionnée(s)" else "Appui long pour sélectionner"
        }
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<Button>(R.id.unlock).setOnClickListener { submitCode() }
        fingerBtn.setOnClickListener { askFingerprint() }
        findViewById<TextView>(R.id.vLock).setOnClickListener { showLock() }
        findViewById<TextView>(R.id.vRestore).setOnClickListener { restoreSelected() }
        findViewById<TextView>(R.id.vDelete).setOnClickListener { deleteSelected() }
        findViewById<TextView>(R.id.vCode).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Changer le code ?")
                .setMessage("Vous allez définir un nouveau code. L’ancien reste valable tant que le nouveau n’est pas confirmé.")
                .setPositiveButton("Continuer") { _, _ ->
                    changing = true
                    showLock()
                }
                .setNegativeButton("Annuler", null)
                .show()
        }

        showLock()
    }

    override fun onResume() {
        super.onResume()
        goingToPlayer = false
    }

    override fun onStop() {
        super.onStop()
        if (!goingToPlayer && !isChangingConfigurations) {
            changing = false
            showLock()
        }
    }

    private fun creating(): Boolean = !Vault.hasCode(this) || changing

    private fun canBio(): Boolean =
        Prefs.bool(this, "bio", false) && Vault.hasCode(this) && !changing &&
            BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun showLock() {
        contentBox.visibility = View.GONE
        lockBox.visibility = View.VISIBLE
        pin.setText("")
        firstCode = null
        adapter.clearSelection()
        if (creating()) {
            info.text = "Créez un code de 4 à 6 chiffres.\nIl ne peut pas être récupéré en cas d’oubli."
            fingerBtn.visibility = View.GONE
        } else {
            info.text = "Entrez votre code pour ouvrir le coffre."
            if (canBio()) {
                fingerBtn.visibility = View.VISIBLE
                askFingerprint()
            } else {
                fingerBtn.visibility = View.GONE
            }
        }
    }

    private fun submitCode() {
        val code = pin.text.toString()
        if (code.length < 4) {
            info.text = "Le code doit contenir au moins 4 chiffres."
            return
        }
        if (System.currentTimeMillis() < lockedUntil) {
            info.text = "Trop d’essais. Patientez 30 secondes."
            return
        }
        if (creating()) {
            val f = firstCode
            if (f == null) {
                firstCode = code
                pin.setText("")
                info.text = "Confirmez le code."
            } else if (f == code) {
                Vault.setCode(this, code)
                changing = false
                toast("Code enregistré.")
                unlock()
            } else {
                firstCode = null
                pin.setText("")
                info.text = "Les codes ne correspondent pas. Recommencez."
            }
        } else if (Vault.check(this, code)) {
            fails = 0
            unlock()
        } else {
            fails++
            pin.setText("")
            if (fails >= 5) {
                fails = 0
                lockedUntil = System.currentTimeMillis() + 30000L
                info.text = "Trop d’essais. Patientez 30 secondes."
            } else {
                info.text = "Code incorrect."
            }
        }
    }

    private fun askFingerprint() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlock()
            }
        })
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Coffre TIA")
            .setSubtitle("Posez votre doigt sur le capteur")
            .setNegativeButtonText("Utiliser le code")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(infoBuilder)
    }

    private fun unlock() {
        pin.setText("")
        lockBox.visibility = View.GONE
        contentBox.visibility = View.VISIBLE
        refresh()
    }

    private fun refresh() {
        items = Vault.list(this)
        adapter.submit(items)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun play(pos: Int) {
        Library.items = items
        goingToPlayer = true
        val i = Intent(this, PlayerActivity::class.java)
        i.putExtra("index", pos)
        startActivity(i)
    }

    private fun restoreSelected() {
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) {
            toast("Sélectionnez d’abord des vidéos (appui long).")
            return
        }
        val dlg = AlertDialog.Builder(this).setMessage("Restauration en cours…").setCancelable(false).show()
        Thread {
            var ok = 0
            for (item in sel) {
                try {
                    Vault.restore(this, item)
                    ok++
                } catch (e: Exception) {
                    // on passe à la suivante
                }
            }
            runOnUiThread {
                dlg.dismiss()
                adapter.clearSelection()
                refresh()
                toast(ok.toString() + " vidéo(s) restaurée(s) dans Movies/TIA.")
            }
        }.start()
    }

    private fun deleteSelected() {
        val sel = adapter.selectedItems()
        if (sel.isEmpty()) {
            toast("Sélectionnez d’abord des vidéos (appui long).")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Supprimer " + sel.size + " vidéo(s) du coffre ?")
            .setMessage("Cette action est définitive.")
            .setPositiveButton("Supprimer") { _, _ ->
                for (item in sel) Vault.delete(item)
                adapter.clearSelection()
                refresh()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    }
}
