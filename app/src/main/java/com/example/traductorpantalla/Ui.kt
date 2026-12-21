package com.example.traductorpantalla

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** Utilidades para armar pantallas sin XML. */
object Ui {
    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun toast(c: Context, msg: String) = Toast.makeText(c, msg, Toast.LENGTH_LONG).show()

    fun rounded(color: String, radiusDp: Int, c: Context) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(c, radiusDp).toFloat()
    }

    fun page(activity: Activity, title: String, subtitle: String? = null): LinearLayout {
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 28), dp(activity, 18), dp(activity, 24))
        }
        col.addView(TextView(activity).apply {
            text = title
            textSize = 26f
            setTextColor(Color.parseColor("#111827"))
        })
        if (subtitle != null) {
            col.addView(TextView(activity).apply {
                text = subtitle
                textSize = 14f
                setTextColor(Color.parseColor("#6B7280"))
                setPadding(0, dp(activity, 2), 0, dp(activity, 12))
            })
        }
        val scroll = ScrollView(activity).apply {
            setBackgroundColor(Color.parseColor("#F3F4F6"))
            isFillViewport = true
            addView(col)
        }
        activity.setContentView(scroll)
        return col
    }

    fun card(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        background = rounded("#FFFFFF", 16, c)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(c, 10) }
    }

    fun button(c: Context, text: String, color: String = "#2563EB", onClick: () -> Unit): Button =
        Button(c).apply {
            this.text = text
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(color, 12, c)
            setOnClickListener { onClick() }
        }

    /** Fila de botones del mismo ancho. */
    fun row(c: Context, vararg views: View): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(c, 8) }
        for (v in views) {
            addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(c, 3)
                marginEnd = dp(c, 3)
            })
        }
    }

    fun langSpinner(c: Context, selected: Lang, onChange: (Lang) -> Unit): Spinner {
        val sp = Spinner(c)
        sp.adapter = ArrayAdapter(c, android.R.layout.simple_spinner_dropdown_item, Langs.all.map { it.name })
        sp.setSelection(Langs.all.indexOfFirst { it.code == selected.code }.coerceAtLeast(0))
        var first = true
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (first) {
                    first = false
                    return
                }
                onChange(Langs.all[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        return sp
    }

    fun setSpinner(sp: Spinner, lang: Lang) {
        sp.setSelection(Langs.all.indexOfFirst { it.code == lang.code }.coerceAtLeast(0))
    }

    fun copy(c: Context, text: String) {
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("traducción", text))
        toast(c, "Copiado")
    }

    fun share(c: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        c.startActivity(Intent.createChooser(send, "Compartir traducción").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Fila «idioma origen ⇄ idioma destino». Nunca deja el mismo idioma en los dos lados. */
class LangRow(
    private val c: Context,
    var from: Lang,
    var to: Lang,
    private val onChanged: () -> Unit = {}
) {
    private val spFrom: Spinner = Ui.langSpinner(c, from) { n ->
        val old = from
        from = n
        if (to.code == n.code) {
            to = old
            Ui.setSpinner(spTo, to)
        }
        onChanged()
    }
    private val spTo: Spinner = Ui.langSpinner(c, to) { n ->
        val old = to
        to = n
        if (from.code == n.code) {
            from = old
            Ui.setSpinner(spFrom, from)
        }
        onChanged()
    }

    val view: LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(spFrom, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Ui.button(c, "⇄", "#6B7280") { swap() }, LinearLayout.LayoutParams(
            Ui.dp(c, 56), LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        addView(spTo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun swap() {
        val a = from
        from = to
        to = a
        Ui.setSpinner(spFrom, from)
        Ui.setSpinner(spTo, to)
        onChanged()
    }
}
