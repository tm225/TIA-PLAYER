package ci.tia.lecteurvideo

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

object Prefs {
    private val KEYS = listOf(
        "theme", "view", "sort", "mindur", "resume", "autonext", "repeat", "speed", "seek",
        "autoplay", "orientation", "resize", "gestures", "keepon", "fullstart", "noisy",
        "focus", "subsize", "bio"
    )

    fun sp(c: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(c)

    fun str(c: Context, k: String, d: String): String = sp(c).getString(k, d) ?: d

    fun bool(c: Context, k: String, d: Boolean): Boolean = sp(c).getBoolean(k, d)

    fun applyTheme(a: Activity) {
        val res = when (str(a, "theme", "ivoire")) {
            "nuit" -> R.style.Theme_TiaNuit
            "lagune" -> R.style.Theme_TiaLagune
            "savane" -> R.style.Theme_TiaSavane
            "clair" -> R.style.Theme_TiaClair
            else -> R.style.Theme_Tia
        }
        a.setTheme(res)
    }

    fun signature(c: Context): String =
        str(c, "theme", "ivoire") + "|" + str(c, "view", "liste") + "|" + str(c, "sort", "date") + "|" + str(c, "mindur", "0")

    fun reset(c: Context) {
        val e = sp(c).edit()
        for (k in KEYS) e.remove(k)
        e.apply()
    }
}
