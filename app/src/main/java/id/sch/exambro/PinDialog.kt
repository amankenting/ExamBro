package id.sch.exambro

import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

object PinDialog {
    /**
     * Menampilkan dialog PIN pengawas.
     * [onDismissed] dipanggil setiap dialog tertutup (benar, salah, atau batal).
     */
    fun ask(
        context: Context,
        title: String,
        onDismissed: () -> Unit = {},
        onSuccess: () -> Unit
    ) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "PIN pengawas"
        }
        val box = FrameLayout(context).apply {
            setPadding(24.dp, 8.dp, 24.dp, 0)
            addView(input)
        }
        var ok = false
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ ->
                if (Prefs.checkPin(context, input.text.toString())) {
                    ok = true
                } else {
                    Toast.makeText(context, "PIN salah", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Batal", null)
            .setOnDismissListener {
                onDismissed()
                if (ok) onSuccess()
            }
            .show()
    }
}
