package com.example.traductorpantalla

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Cuadro con el resultado y los botones: escuchar, copiar, compartir y guardar en favoritos. */
class ResultPanel(private val a: Activity, private val speaker: Speaker) {
    val view: LinearLayout = Ui.card(a)
    private val original = TextView(a)
    private val result = TextView(a)
    private var entryId = -1L
    private var dst = ""
    private var dstLang: Lang = Langs.all[0]
    private val favButton: Button

    init {
        original.apply {
            textSize = 13f
            setTextColor(Color.parseColor("#6B7280"))
            setTextIsSelectable(true)
        }
        result.apply {
            textSize = 20f
            setTextColor(Color.parseColor("#111827"))
            setTextIsSelectable(true)
            setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4))
        }
        view.addView(original)
        view.addView(result)
        favButton = Ui.button(a, "☆ Guardar", "#D97706") { toggleFav() }
        view.addView(Ui.row(
            a,
            Ui.button(a, "🔊 Escuchar", "#2563EB") { speaker.speak(dst, dstLang) },
            Ui.button(a, "Copiar", "#6B7280") { Ui.copy(a, dst) },
            Ui.button(a, "Compartir", "#6B7280") { Ui.share(a, dst) }
        ))
        view.addView(Ui.row(a, favButton))
        view.visibility = View.GONE
    }

    fun show(src: String, translated: String, srcLang: Lang, dstLang: Lang) {
        this.dst = translated
        this.dstLang = dstLang
        original.text = "${srcLang.name}: $src"
        result.text = translated
        entryId = History.add(a, src, translated, srcLang.code, dstLang.code)
        refreshFav()
        view.visibility = View.VISIBLE
    }

    fun hide() {
        view.visibility = View.GONE
    }

    private fun toggleFav() {
        if (entryId < 0) return
        History.setFav(a, entryId, !History.isFav(a, entryId))
        refreshFav()
    }

    private fun refreshFav() {
        favButton.text = if (entryId >= 0 && History.isFav(a, entryId)) "★ En favoritos" else "☆ Guardar en favoritos"
    }
}
