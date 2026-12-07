package id.sch.exambro

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityManager
import java.io.File

/** Pemeriksaan keamanan perangkat sebelum dan selama ujian. */
object SecurityChecker {

    class Result(val blockers: List<String>, val warnings: List<String>)

    /** Aplikasi AI/pencari jawaban yang umum. Hanya jadi peringatan (dicatat ke log). */
    val AI_APPS: Map<String, String> = linkedMapOf(
        "com.openai.chatgpt" to "ChatGPT",
        "com.google.android.apps.bard" to "Gemini",
        "com.microsoft.copilot" to "Copilot",
        "ai.perplexity.app.android" to "Perplexity",
        "com.deepseek.chat" to "DeepSeek",
        "com.anthropic.claude" to "Claude",
        "com.google.ar.lens" to "Google Lens",
        "com.microblink.photomath" to "Photomath"
    )

    /** Pemeriksaan awal sebelum ujian dimulai (lebih lengkap). */
    fun preflight(ctx: Context): Result {
        val blockers = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        blockers += live(ctx)

        if (isRooted()) blockers += "Perangkat ter-root"
        if (isEmulator()) blockers += "Perangkat terdeteksi sebagai emulator"
        if (Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) {
            blockers += "Opsi pengembang (Developer options) aktif"
        }

        for ((pkg, name) in AI_APPS) {
            if (isInstalled(ctx, pkg)) warnings += "Aplikasi AI terpasang: $name"
        }
        return Result(blockers, warnings)
    }

    /** Pemeriksaan ringan yang diulang selama ujian. */
    fun live(ctx: Context): List<String> {
        val out = mutableListOf<String>()
        try {
            out += accessibilityIssues(ctx)
        } catch (_: Exception) {
        }
        try {
            if (Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1) {
                out += "USB debugging aktif"
            }
        } catch (_: Exception) {
        }
        try {
            if (hasExternalDisplay(ctx)) out += "Layar eksternal / screen cast terdeteksi"
        } catch (_: Exception) {
        }
        try {
            if (isVpnActive(ctx)) out += "VPN aktif"
        } catch (_: Exception) {
        }
        return out
    }

    private fun accessibilityIssues(ctx: Context): List<String> {
        val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val out = mutableListOf<String>()
        for (info in am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            val resolve = info.resolveInfo ?: continue
            val appInfo = resolve.serviceInfo?.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!isSystem) {
                out += "Layanan aksesibilitas aktif: ${resolve.loadLabel(ctx.packageManager)}"
            }
        }
        return out
    }

    private fun hasExternalDisplay(ctx: Context): Boolean {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        if (dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).isNotEmpty()) return true
        return dm.displays.count { it.state == Display.STATE_ON } > 1
    }

    @Suppress("DEPRECATION")
    private fun isVpnActive(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.allNetworks.any {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }

    private fun isRooted(): Boolean {
        if (Build.TAGS?.contains("test-keys") == true) return true
        val paths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/system/app/Superuser.apk", "/data/adb/magisk"
        )
        return paths.any { File(it).exists() }
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.contains("emulator") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK built for") ||
            Build.MANUFACTURER.contains("Genymotion") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu")

    private fun isInstalled(ctx: Context, pkg: String): Boolean =
        try {
            ctx.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }
}
