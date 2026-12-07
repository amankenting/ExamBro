package id.sch.exambro

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Layar pengaturan pengawas: URL ujian, PIN, URL log, batas pelanggaran. */
class SetupActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val hasPin = Prefs.hasPin(this)

        val title = TextView(this).apply {
            text = "Pengaturan ExamBro"
            textSize = 22f
            setTextColor(0xFF1E3A8A.toInt())
        }
        val urlInput = EditText(this).apply {
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setText(Prefs.url(this@SetupActivity))
            hint = "https://..."
        }
        val pinInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "PIN"
        }
        val logInput = EditText(this).apply {
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setText(Prefs.logUrl(this@SetupActivity))
            hint = "https://server/log.php (opsional)"
        }
        val maxInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(Prefs.maxViolations(this@SetupActivity).toString())
        }

        val save = Button(this).apply {
            text = "Simpan"
            setOnClickListener {
                val url = urlInput.text.toString().trim()
                val pin = pinInput.text.toString().trim()
                val logUrl = logInput.text.toString().trim()
                val max = maxInput.text.toString().toIntOrNull() ?: 3

                if (!(url.startsWith("http://") || url.startsWith("https://"))) {
                    toast("URL ujian harus diawali http:// atau https://")
                    return@setOnClickListener
                }
                if (logUrl.isNotEmpty() && !(logUrl.startsWith("http://") || logUrl.startsWith("https://"))) {
                    toast("URL log harus diawali http:// atau https://")
                    return@setOnClickListener
                }
                if ((!hasPin || pin.isNotEmpty()) && pin.length < 4) {
                    toast("PIN minimal 4 angka")
                    return@setOnClickListener
                }
                Prefs.save(this@SetupActivity, url, pin, logUrl, max)
                finish()
            }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp, 24.dp, 24.dp, 24.dp)
            addView(title)
            addView(label("URL ujian (contoh: http://192.168.1.11)"), lp(24))
            addView(urlInput)
            addView(
                label(if (hasPin) "PIN pengawas baru (kosongkan jika tidak diganti)" else "PIN pengawas (min. 4 angka)"),
                lp(16)
            )
            addView(pinInput)
            addView(label("URL log pelanggaran (opsional, menerima POST)"), lp(16))
            addView(logInput)
            addView(label("Batas pelanggaran sebelum ujian dikunci"), lp(16))
            addView(maxInput)
            addView(save, lp(24))
        }
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun label(text: String) = TextView(this).apply { this.text = text }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top.dp }
}
