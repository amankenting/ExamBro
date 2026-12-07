package id.sch.exambro

import android.content.Context
import android.content.res.Resources
import java.security.MessageDigest

/** Penyimpanan pengaturan: URL ujian, PIN pengawas (hash), URL log, batas pelanggaran. */
object Prefs {
    private const val FILE = "exambro"
    private const val KEY_URL = "url"
    private const val KEY_PIN = "pin_hash"
    private const val KEY_LOG_URL = "log_url"
    private const val KEY_MAX = "max_violations"
    private const val SALT = "exambro-v2"

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun url(c: Context): String = sp(c).getString(KEY_URL, "") ?: ""
    fun logUrl(c: Context): String = sp(c).getString(KEY_LOG_URL, "") ?: ""
    fun maxViolations(c: Context): Int = sp(c).getInt(KEY_MAX, 3).coerceIn(1, 20)

    fun hasPin(c: Context): Boolean = !sp(c).getString(KEY_PIN, "").isNullOrEmpty()

    fun isConfigured(c: Context): Boolean = url(c).isNotBlank() && hasPin(c)

    fun save(c: Context, url: String, newPin: String?, logUrl: String, maxViolations: Int) {
        val e = sp(c).edit()
            .putString(KEY_URL, url.trim())
            .putString(KEY_LOG_URL, logUrl.trim())
            .putInt(KEY_MAX, maxViolations.coerceIn(1, 20))
        if (!newPin.isNullOrEmpty()) e.putString(KEY_PIN, hash(newPin))
        e.apply()
    }

    fun checkPin(c: Context, input: String): Boolean {
        val saved = sp(c).getString(KEY_PIN, "") ?: ""
        return saved.isNotEmpty() && saved == hash(input)
    }

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((SALT + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }
}

val Int.dp: Int get() = (this * Resources.getSystem().displayMetrics.density).toInt()
