package id.sch.exambro

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** Layar awal: identitas siswa, pemeriksaan keamanan, lalu mulai ujian. */
class MainActivity : AppCompatActivity() {

    private lateinit var urlText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val title = TextView(this).apply {
            text = "ExamBro"
            textSize = 30f
            setTextColor(0xFF1E3A8A.toInt())
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Browser ujian aman"
            gravity = Gravity.CENTER
        }
        urlText = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 12f
        }
        val start = Button(this).apply {
            text = "Mulai Ujian"
            setOnClickListener { beginExam() }
        }
        val settings = Button(this).apply {
            text = "Pengaturan (pengawas)"
            setOnClickListener {
                if (Prefs.hasPin(this@MainActivity)) {
                    PinDialog.ask(this@MainActivity, "Masukkan PIN pengawas") {
                        startActivity(Intent(this@MainActivity, SetupActivity::class.java))
                    }
                } else {
                    startActivity(Intent(this@MainActivity, SetupActivity::class.java))
                }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32.dp, 32.dp, 32.dp, 32.dp)
            addView(title)
            addView(subtitle)
            addView(urlText, lp(16))
            addView(start, lp(32))
            addView(settings, lp(8))
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val url = Prefs.url(this)
        urlText.text = if (url.isBlank()) "Belum dikonfigurasi" else url
        if (!Prefs.isConfigured(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    private fun beginExam() {
        if (!Prefs.isConfigured(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
            return
        }
        val nameInput = EditText(this).apply {
            hint = "Nama / kelas siswa"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val box = FrameLayout(this).apply {
            setPadding(24.dp, 8.dp, 24.dp, 0)
            addView(nameInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Identitas siswa")
            .setView(box)
            .setPositiveButton("Lanjut") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.length < 3) {
                    Toast.makeText(this, "Isi nama dengan benar", Toast.LENGTH_SHORT).show()
                } else {
                    runPreflight(name)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun runPreflight(student: String) {
        val result = SecurityChecker.preflight(this)
        if (result.blockers.isEmpty()) {
            launchExam(student)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Pemeriksaan keamanan gagal")
            .setMessage(
                result.blockers.joinToString("\n") { "• $it" } +
                    "\n\nNonaktifkan hal di atas lalu coba lagi."
            )
            .setCancelable(false)
            .setPositiveButton("Periksa lagi") { _, _ -> runPreflight(student) }
            .setNeutralButton("Lewati (pengawas)") { _, _ ->
                PinDialog.ask(this, "PIN pengawas") { launchExam(student) }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun launchExam(student: String) {
        startActivity(
            Intent(this, ExamActivity::class.java).putExtra(ExamActivity.EXTRA_STUDENT, student)
        )
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top.dp }
}
