package com.example.traductorpantalla

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Elige una foto o captura de la galería, lee el texto y lo traduce. */
class PhotoActivity : ComponentActivity() {

    private lateinit var speaker: Speaker
    private lateinit var row: LangRow
    private lateinit var panel: ResultPanel
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private val picker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) process(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val col = Ui.page(
            this, "🖼️ Foto o galería",
            "Elige una imagen con texto (captura de un juego, un cartel, un documento) y se traduce."
        )

        row = LangRow(this, Prefs.foreign(this), Prefs.mine(this))
        col.addView(row.view)

        col.addView(Ui.row(this, Ui.button(this, "Elegir imagen de la galería", "#7C3AED") {
            picker.launch("image/*")
        }))

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#6B7280"))
            setPadding(0, Ui.dp(this@PhotoActivity, 8), 0, 0)
        }
        col.addView(status)

        preview = ImageView(this).apply {
            adjustViewBounds = true
            maxHeight = Ui.dp(this@PhotoActivity, 240)
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        col.addView(preview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@PhotoActivity, 8) })

        panel = ResultPanel(this, speaker)
        col.addView(panel.view)
    }

    private fun process(uri: Uri) {
        panel.hide()
        preview.setImageURI(uri)
        preview.visibility = View.VISIBLE
        val from = row.from
        val to = row.to
        if (!from.latin) {
            status.text = "Solo se puede leer texto con alfabeto latino (español, inglés, francés…). " +
                "Elige otro idioma de origen."
            return
        }
        val image = try {
            InputImage.fromFilePath(this, uri)
        } catch (e: Exception) {
            status.text = "No pude abrir la imagen."
            return
        }
        status.text = "Leyendo el texto de la imagen…"
        recognizer.process(image)
            .addOnSuccessListener { vt ->
                val text = vt.text.trim()
                if (text.isEmpty()) {
                    status.text = "No encontré texto en la imagen."
                } else {
                    status.text = "Traduciendo…"
                    TranslatorHub.translate(from.code, to.code, text, { r ->
                        status.text = ""
                        panel.show(text, r, from, to)
                    }, { m ->
                        status.text = m
                    })
                }
            }
            .addOnFailureListener {
                status.text = "No pude leer el texto de la imagen."
            }
    }

    override fun onDestroy() {
        speaker.shutdown()
        recognizer.close()
        super.onDestroy()
    }
}
