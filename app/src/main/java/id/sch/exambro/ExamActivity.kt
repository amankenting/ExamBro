package id.sch.exambro

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Layar ujian: WebView terkunci ke satu host, anti screenshot, anti overlay,
 * anti salin/tempel, deteksi aksesibilitas/layar eksternal/VPN, mode kiosk,
 * pelaporan pelanggaran, dan keluar hanya dengan PIN pengawas.
 */
class ExamActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_STUDENT = "student"

        /** Script yang disuntikkan ke setiap halaman untuk mematikan salin/tempel/seleksi. */
        private const val HARDEN_JS = """
            (function(){
              if (window.__exambro) return; window.__exambro = true;
              var block = function(e){ e.preventDefault(); e.stopPropagation(); return false; };
              ['copy','cut','paste','contextmenu','dragstart','drop'].forEach(function(t){
                document.addEventListener(t, block, true);
              });
              document.addEventListener('selectstart', function(e){
                var tag = (e.target && e.target.tagName || '').toLowerCase();
                if (tag === 'input' || tag === 'textarea') return;
                return block(e);
              }, true);
              document.addEventListener('keydown', function(e){
                var k = (e.key || '').toLowerCase();
                if ((e.ctrlKey || e.metaKey) && ['c','v','x','a','p','s','u'].indexOf(k) > -1) return block(e);
                if (k === 'f12' || k === 'printscreen') return block(e);
              }, true);
              var st = document.createElement('style');
              st.textContent = '*{-webkit-user-select:none!important;user-select:none!important;-webkit-touch-callout:none!important}'
                + 'input,textarea,[contenteditable]{-webkit-user-select:text!important;user-select:text!important}';
              (document.head || document.documentElement).appendChild(st);
              function harden(){
                var els = document.querySelectorAll('input,textarea');
                for (var i = 0; i < els.length; i++) {
                  var el = els[i];
                  el.setAttribute('autocomplete','off');
                  el.setAttribute('autocorrect','off');
                  el.setAttribute('autocapitalize','off');
                  el.setAttribute('spellcheck','false');
                }
              }
              harden();
              new MutationObserver(harden).observe(document.documentElement, {childList:true, subtree:true});
            })();
        """
    }

    /** WebView tanpa toolbar seleksi teks (mencegah "Tanya AI", terjemah, dll). */
    private class SecureWebView(context: Context) : WebView(context) {
        override fun startActionMode(callback: ActionMode.Callback?): ActionMode? = null
        override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = null
    }

    private lateinit var webView: SecureWebView
    private lateinit var progress: ProgressBar
    private lateinit var warning: LinearLayout
    private lateinit var warningText: TextView
    private lateinit var warningBtn: Button

    private val handler = Handler(Looper.getMainLooper())
    private val activeIssues = mutableSetOf<String>()

    private var student = ""
    private var examUrl = ""
    private var examHost = ""
    private var maxViolations = 3
    private var violations = 0
    private var focusLost = false
    private var pinDialogOpen = false
    private var locked = false
    private var exiting = false

    private val watchdog = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1500)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Anti screenshot / rekam layar / asisten layar / thumbnail recent apps.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)

        examUrl = Prefs.url(this)
        examHost = Uri.parse(examUrl).host ?: ""
        maxViolations = Prefs.maxViolations(this)
        student = intent.getStringExtra(EXTRA_STUDENT) ?: ""
        if (examUrl.isBlank() || examHost.isBlank()) {
            Toast.makeText(this, "URL ujian belum diatur", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        applyDeviceOwnerPolicies(enable = true)
        buildUi()
        setupWebView()
        hideSystemBars()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                Toast.makeText(
                    this@ExamActivity,
                    "Gunakan tombol menu (kanan atas) dan PIN pengawas untuk keluar",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        if (savedInstanceState == null) {
            ViolationReporter.report(this, student, "START", "Ujian dimulai", 0)
            SecurityChecker.preflight(this).warnings.forEach {
                ViolationReporter.report(this, student, "INFO", it, 0)
            }
            webView.loadUrl(examUrl)
        } else {
            webView.restoreState(savedInstanceState)
        }

        handler.postDelayed(watchdog, 1500)
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = FrameLayout(this)

        webView = SecureWebView(this)
        root.addView(
            webView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(
            progress,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 4.dp).apply { gravity = Gravity.TOP }
        )

        val exitBtn = TextView(this).apply {
            text = "⋮"
            textSize = 22f
            setTextColor(Color.WHITE)
            setBackgroundColor(0x55000000)
            gravity = Gravity.CENTER
            alpha = 0.5f
            setOnClickListener { askExit() }
        }
        root.addView(
            exitBtn,
            FrameLayout.LayoutParams(40.dp, 40.dp).apply { gravity = Gravity.TOP or Gravity.END }
        )

        warningText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }
        warningBtn = Button(this).apply {
            text = "Kembali ke ujian"
            setOnClickListener {
                if (locked) askUnlock() else warning.visibility = View.GONE
            }
        }
        warning = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xF2B91C1C.toInt())
            setPadding(32.dp, 32.dp, 32.dp, 32.dp)
            visibility = View.GONE
            isClickable = true
            addView(warningText)
            addView(
                warningBtn,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 24.dp }
            )
        }
        root.addView(
            warning,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Tolak sentuhan jika layar tertutup overlay aplikasi lain.
        root.filterTouchesWhenObscured = true
        webView.filterTouchesWhenObscured = true

        // Sembunyikan isi layar dari layanan aksesibilitas, autofill, dan content capture.
        root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 26) {
            root.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        if (Build.VERSION.SDK_INT >= 30) {
            root.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }

        setContentView(root)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = userAgentString + " ExamBro/1.0"
        }

        webView.isLongClickable = false
        webView.setOnLongClickListener { true }
        webView.isHapticFeedbackEnabled = false

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host ?: ""
                val allowed = host.equals(examHost, ignoreCase = true)
                if (!allowed) {
                    Toast.makeText(this@ExamActivity, "Situs ini diblokir selama ujian", Toast.LENGTH_SHORT).show()
                    ViolationReporter.report(
                        this@ExamActivity, student, "BLOCKED_URL", request.url.toString(), violations
                    )
                }
                return !allowed
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view.evaluateJavascript(HARDEN_JS, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                view.evaluateJavascript(HARDEN_JS, null)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    val html = """
                        <html><body style="font-family:sans-serif;text-align:center;padding:48px">
                        <h2>Tidak dapat terhubung ke server ujian</h2>
                        <p>Periksa koneksi WiFi, lalu coba lagi.</p>
                        <p><a href="$examUrl">Coba lagi</a></p>
                        </body></html>
                    """.trimIndent()
                    view.loadDataWithBaseURL(examUrl, html, "text/html", "UTF-8", null)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }
    }

    // ---------- Mode kiosk / Device Owner ----------

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun lockTask() {
        try {
            startLockTask()
        } catch (_: Exception) {
        }
    }

    /** Jika aplikasi dijadikan Device Owner: kunci penuh tanpa tombol sistem dan blokir capture. */
    private fun applyDeviceOwnerPolicies(enable: Boolean) {
        try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (!dpm.isDeviceOwnerApp(packageName)) return
            val admin = ComponentName(this, AdminReceiver::class.java)
            if (enable) {
                dpm.setLockTaskPackages(admin, arrayOf(packageName))
                if (Build.VERSION.SDK_INT >= 28) {
                    dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
                }
            }
            dpm.setScreenCaptureDisabled(admin, enable)
        } catch (_: Exception) {
        }
    }

    override fun onStart() {
        super.onStart()
        if (!exiting) lockTask()
    }

    // ---------- Deteksi pelanggaran ----------

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            if (focusLost && !pinDialogOpen && !exiting) {
                focusLost = false
                registerViolation("FOCUS", "Anda meninggalkan layar ujian")
            }
        } else if (!pinDialogOpen && !exiting) {
            focusLost = true
        }
    }

    /** Dijalankan tiap 1,5 detik: bersihkan clipboard dan periksa kondisi perangkat. */
    private fun tick() {
        clearClipboard()
        if (exiting) return

        val issues = mutableSetOf<String>()
        issues += SecurityChecker.live(this)
        if (Build.VERSION.SDK_INT >= 24 && isInMultiWindowMode) {
            issues += "Mode layar terbagi / multi-window terdeteksi"
        }
        for (issue in issues) {
            if (activeIssues.add(issue)) registerViolation("SECURITY", issue)
        }
        activeIssues.retainAll(issues)
    }

    private fun clearClipboard() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (!cm.hasPrimaryClip()) return
            if (Build.VERSION.SDK_INT >= 28) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (_: Exception) {
        }
    }

    private fun registerViolation(type: String, detail: String) {
        violations++
        ViolationReporter.report(this, student, type, detail, violations)
        if (locked) return
        if (violations >= maxViolations) {
            lockExam(detail)
        } else {
            warningText.text = "PERINGATAN\n\n$detail\n\n" +
                "Pelanggaran: $violations dari $maxViolations.\n" +
                "Jika mencapai batas, ujian akan dikunci."
            warningBtn.text = "Kembali ke ujian"
            warning.visibility = View.VISIBLE
        }
    }

    private fun lockExam(detail: String) {
        locked = true
        webView.visibility = View.INVISIBLE
        webView.onPause()
        warningText.text = "UJIAN DIKUNCI\n\n$detail\n\nBatas pelanggaran tercapai. Hubungi pengawas."
        warningBtn.text = "Buka kunci (pengawas)"
        warning.visibility = View.VISIBLE
        ViolationReporter.report(this, student, "LOCKED", detail, violations)
    }

    private fun askUnlock() {
        pinDialogOpen = true
        PinDialog.ask(
            this,
            "Buka kunci ujian",
            onDismissed = { pinDialogOpen = false },
            onSuccess = {
                locked = false
                violations = 0
                webView.visibility = View.VISIBLE
                webView.onResume()
                warning.visibility = View.GONE
                ViolationReporter.report(this, student, "UNLOCK", "Dibuka oleh pengawas", 0)
            }
        )
    }

    // ---------- Keluar dengan PIN ----------

    private fun askExit() {
        pinDialogOpen = true
        PinDialog.ask(
            this,
            "Keluar dari ujian",
            onDismissed = { pinDialogOpen = false },
            onSuccess = { exitExam() }
        )
    }

    private fun exitExam() {
        exiting = true
        handler.removeCallbacks(watchdog)
        ViolationReporter.report(this, student, "EXIT", "Keluar dengan PIN pengawas", violations)
        applyDeviceOwnerPolicies(enable = false)
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
