package id.sch.exambro

import android.content.Context
import android.provider.Settings
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Mengirim log kejadian ke server (opsional) lewat HTTP POST form:
 * device, student, type, detail, count, time.
 */
object ViolationReporter {

    fun report(ctx: Context, student: String, type: String, detail: String, count: Int) {
        val logUrl = Prefs.logUrl(ctx)
        if (logUrl.isBlank()) return
        val deviceId = try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        } catch (_: Exception) {
            ""
        }
        val body = listOf(
            "device" to deviceId,
            "student" to student,
            "type" to type,
            "detail" to detail,
            "count" to count.toString(),
            "time" to System.currentTimeMillis().toString()
        ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

        thread(isDaemon = true) {
            try {
                val conn = URL(logUrl).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                OutputStreamWriter(conn.outputStream).use { it.write(body) }
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}
