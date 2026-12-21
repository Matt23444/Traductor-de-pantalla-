package com.example.traductorpantalla

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Historial de traducciones y favoritos. */
class HistoryActivity : ComponentActivity() {

    private var onlyFavs = false
    private lateinit var list: LinearLayout
    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val col = Ui.page(this, "🕘 Historial y favoritos", "Tus últimas traducciones. Toca ☆ para guardar una en favoritos.")
        col.addView(Ui.row(
            this,
            Ui.button(this, "Todo", "#2563EB") {
                onlyFavs = false
                render()
            },
            Ui.button(this, "★ Favoritos", "#D97706") {
                onlyFavs = true
                render()
            },
            Ui.button(this, "Borrar", "#DC2626") { confirmClear() }
        ))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list)
        render()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage("¿Borrar el historial? Los favoritos se conservan.")
            .setPositiveButton("Borrar") { _, _ ->
                History.clear(this, true)
                render()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun render() {
        list.removeAllViews()
        val items = History.all(this).filter { !onlyFavs || it.fav }
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = if (onlyFavs) "Aún no tienes favoritos." else "Aún no hay traducciones guardadas."
                textSize = 15f
                setTextColor(Color.parseColor("#6B7280"))
                setPadding(0, Ui.dp(this@HistoryActivity, 20), 0, 0)
            })
            return
        }
        for (e in items) list.addView(entryCard(e))
    }

    private fun entryCard(e: Entry): LinearLayout {
        val card = Ui.card(this)
        card.addView(TextView(this).apply {
            text = "${Langs.byCode(e.srcLang).name} → ${Langs.byCode(e.dstLang).name}"
            textSize = 12f
            setTextColor(Color.parseColor("#6B7280"))
        })
        card.addView(TextView(this).apply {
            text = e.src
            textSize = 14f
            setTextColor(Color.parseColor("#374151"))
            setTextIsSelectable(true)
        })
        card.addView(TextView(this).apply {
            text = e.dst
            textSize = 18f
            setTextColor(Color.parseColor("#111827"))
            setTextIsSelectable(true)
            setPadding(0, Ui.dp(this@HistoryActivity, 6), 0, 0)
        })
        card.addView(Ui.row(
            this,
            Ui.button(this, if (e.fav) "★" else "☆", "#D97706") {
                History.setFav(this, e.id, !e.fav)
                render()
            },
            Ui.button(this, "🔊", "#2563EB") { speaker.speak(e.dst, Langs.byCode(e.dstLang)) },
            Ui.button(this, "📋", "#6B7280") { Ui.copy(this, e.dst) },
            Ui.button(this, "📤", "#6B7280") { Ui.share(this, e.dst) },
            Ui.button(this, "🗑", "#DC2626") {
                History.delete(this, e.id)
                render()
            }
        ))
        return card
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }
}
