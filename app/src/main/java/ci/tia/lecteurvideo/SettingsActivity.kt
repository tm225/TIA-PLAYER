package ci.tia.lecteurvideo

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.container, SettingsFragment()).commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs, rootKey)

        val themePref = findPreference<ListPreference>("theme")
        themePref?.setOnPreferenceChangeListener { _, _ ->
            activity?.window?.decorView?.post { activity?.recreate() }
            true
        }

        findPreference<Preference>("vault")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), VaultActivity::class.java))
            true
        }

        val bio = findPreference<SwitchPreferenceCompat>("bio")
        val can = BiometricManager.from(requireContext())
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        if (!can) {
            bio?.isEnabled = false
            bio?.summary = "Aucune empreinte enregistrée sur ce téléphone"
        } else {
            bio?.summary = "Le code reste toujours disponible"
        }

        findPreference<Preference>("reset")?.setOnPreferenceClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Réinitialiser les réglages ?")
                .setMessage("Tous les réglages reviendront à leur valeur d’origine.")
                .setPositiveButton("Réinitialiser") { _, _ ->
                    Prefs.reset(requireContext())
                    activity?.recreate()
                }
                .setNegativeButton("Annuler", null)
                .show()
            true
        }
    }
}
