package com.example.traductorpantalla

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Escribe o pega un texto y tradúcelo. */
class TextActivity : ComponentActivity() {

    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val col = Ui.page(this, "✍️ Texto escrito", "Escribe o pega un texto y tradúcelo.")

        val row = LangRow(this, Prefs.foreign(this), Prefs.mine(this))
        col.addView(row.view)

        val input = EditText(this).apply {
            hint = "Escribe o pega aquí…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            gravity = android.view.Gravity.TOP
            setTextColor(Color.parseColor("#111827"))
            background = Ui.rounded("#FFFFFF", 12, this@TextActivity)
            setPadding(Ui.dp(this@TextActivity, 12), Ui.dp(this@TextActivity, 10), Ui.dp(this@TextActivity, 12), Ui.dp(this@TextActivity, 10))
        }
        col.addView(input, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@TextActivity, 10) })

        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#6B7280"))
        }
        val panel = ResultPanel(this, speaker)

        col.addView(Ui.row(
            this,
            Ui.button(this, "Traducir", "#2563EB") {
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    Ui.toast(this, "Escribe algo para traducir.")
                } else {
                    status.text = "Traduciendo…"
                    val from = row.from
                    val to = row.to
                    TranslatorHub.translate(from.code, to.code, text, { r ->
                        status.text = ""
                        panel.show(text, r, from, to)
                    }, { m ->
                        status.text = m
                    })
                }
            },
            Ui.button(this, "Borrar", "#6B7280") {
                input.setText("")
                panel.hide()
                status.text = ""
            }
        ))
        col.addView(status)
        col.addView(panel.view)
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }
}
