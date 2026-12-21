package com.example.traductorpantalla

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Menú principal: el usuario elige qué traductor quiere, de forma independiente.
 *  - Flotantes: pantalla, micrófono y subtítulos en vivo.
 *  - Pantallas: conversación, texto escrito, foto/galería e historial.
 */
class MainActivity : ComponentActivity() {

    private enum class Mode { SCREEN, MIC, SUBS, LOUD }

    /** Qué opción pidió el usuario; se recuerda mientras se piden los permisos. */
    private var pending: Mode? = null

    private var mine: Lang = Langs.all[0]
    private var foreign: Lang = Langs.all[1]
    private lateinit var spMine: Spinner
    private lateinit var spForeign: Spinner

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Sigue aunque el permiso se niegue: la app funciona igual.
            continueAfterNotifications()
        }

    private val microphonePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startMic()
            } else {
                toast("Sin permiso de micrófono no se puede usar esta opción.")
            }
        }

    private val screenCapture =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                val intent = Intent(this, OverlayService::class.java)
                    .setAction(OverlayService.ACTION_START)
                    .putExtra(OverlayService.EXTRA_RESULT_CODE, result.resultCode)
                    .putExtra(OverlayService.EXTRA_RESULT_DATA, data)
                ContextCompat.startForegroundService(this, intent)
                moveTaskToBack(true)
            } else {
                toast("No se concedió el permiso de captura de pantalla.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    // ---------------------------------------------------------------- Interfaz

    private fun buildUi(): View {
        mine = Prefs.mine(this)
        foreign = Prefs.foreign(this)
        val pad = dp(20)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(32), pad, pad)
        }

        column.addView(TextView(this).apply {
            text = "Traductor"
            textSize = 30f
            setTextColor(Color.parseColor("#111827"))
        })
        column.addView(TextView(this).apply {
            text = "Elige qué quieres usar. Cada opción funciona por separado."
            textSize = 15f
            setTextColor(Color.parseColor("#6B7280"))
            setPadding(0, dp(4), 0, dp(14))
        })

        // Idiomas
        spMine = Ui.langSpinner(this, mine) { n ->
            val old = mine
            mine = n
            if (foreign.code == n.code) {
                foreign = old
                Ui.setSpinner(spForeign, foreign)
            }
            Prefs.set(this, mine, foreign)
        }
        spForeign = Ui.langSpinner(this, foreign) { n ->
            val old = foreign
            foreign = n
            if (mine.code == n.code) {
                mine = old
                Ui.setSpinner(spMine, mine)
            }
            Prefs.set(this, mine, foreign)
        }
        val langCard = Ui.card(this)
        langCard.addView(label("🌐 Mi idioma"))
        langCard.addView(spMine)
        langCard.addView(label("Idioma que quiero traducir"))
        langCard.addView(spForeign)
        column.addView(langCard)

        column.addView(section("Flotantes (se quedan sobre otras apps)"))
        column.addView(menuCard("📺", "Traducir pantalla", "Una lente sobre el texto de juegos, videos o páginas. Modo AUTO y velocidad.", "#2563EB") { begin(Mode.SCREEN) })
        column.addView(menuCard("🎤", "Traducir con micrófono", "Hablas en tu idioma y la app lo dice en voz alta en el otro.", "#DB2777") { begin(Mode.MIC) })
        column.addView(menuCard("🔊", "Hablar al receptor (altavoz)", "Hablas en tu idioma y tras una pausa sale en voz alta, a todo volumen, en el idioma de quien tienes enfrente.", "#16A34A") { begin(Mode.LOUD) })
        val receiverCard = Ui.card(this)
        receiverCard.addView(label("Idioma del receptor (para la opción de altavoz)"))
        receiverCard.addView(Ui.langSpinner(this, Prefs.receiver(this)) { n -> Prefs.setReceiver(this, n) })
        column.addView(receiverCard)
        column.addView(menuCard("🎧", "Subtítulos en vivo", "Escucha lo que suena (video, serie, llamada) y muestra la traducción abajo.", "#0D9488") { begin(Mode.SUBS) })

        column.addView(section("Herramientas"))
        column.addView(menuCard("💬", "Conversación", "Dos personas hablan en idiomas distintos; la app traduce en ambos sentidos.", "#7C3AED") {
            startActivity(Intent(this, ConversationActivity::class.java))
        })
        column.addView(menuCard("✍️", "Texto escrito", "Escribe o pega un texto, tradúcelo, escúchalo, cópialo o compártelo.", "#EA580C") {
            startActivity(Intent(this, TextActivity::class.java))
        })
        column.addView(menuCard("🖼️", "Foto o galería", "Elige una imagen o captura con texto y la app lo lee y lo traduce.", "#0284C7") {
            startActivity(Intent(this, PhotoActivity::class.java))
        })
        column.addView(menuCard("🕘", "Historial y favoritos", "Todas tus traducciones guardadas, con ⭐ para tus favoritas.", "#D97706") {
            startActivity(Intent(this, HistoryActivity::class.java))
        })

        column.addView(Button(this).apply {
            text = "Detener todo (lente, micrófono y subtítulos)"
            isAllCaps = false
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
                toast("Traductores detenidos.")
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        column.addView(TextView(this).apply {
            text = "La primera vez que usas un idioma se descarga (unos 30 MB), así que necesitas internet. " +
                "El reconocimiento de voz también necesita conexión. Puedes usar las opciones flotantes a la vez " +
                "(salvo micrófono y subtítulos, que comparten el micrófono)."
            textSize = 13f
            setTextColor(Color.parseColor("#6B7280"))
            setPadding(0, dp(16), 0, 0)
        })

        return ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F3F4F6"))
            isFillViewport = true
            addView(column)
        }
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.parseColor("#6B7280"))
        setPadding(0, dp(6), 0, 0)
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.parseColor("#374151"))
        setPadding(dp(4), dp(18), 0, dp(2))
    }

    /** Tarjeta completa clicable. */
    private fun menuCard(emoji: String, title: String, description: String, color: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.parseColor(color))
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
        card.addView(TextView(this).apply {
            text = "$emoji  $title  ›"
            textSize = 18f
            setTextColor(Color.parseColor(color))
        })
        card.addView(TextView(this).apply {
            text = description
            textSize = 13.5f
            setTextColor(Color.parseColor("#374151"))
            setPadding(0, dp(4), 0, 0)
        })
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
        return card
    }

    private fun optionCard(
        emoji: String,
        title: String,
        subtitle: String,
        description: String,
        buttonText: String,
        color: String,
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
            }
            elevation = dp(2).toFloat()
        }
        card.addView(TextView(this).apply {
            text = "$emoji  $title"
            textSize = 20f
            setTextColor(Color.parseColor("#111827"))
        })
        card.addView(TextView(this).apply {
            text = subtitle
            textSize = 14f
            setTextColor(Color.parseColor(color))
            setPadding(0, dp(2), 0, dp(8))
        })
        card.addView(TextView(this).apply {
            text = description
            textSize = 14f
            setTextColor(Color.parseColor("#374151"))
            setPadding(0, 0, 0, dp(12))
        })
        card.addView(Button(this).apply {
            text = buttonText
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { onClick() }
        })
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) }
        return card
    }

    // ---------------------------------------------------------------- Permisos y arranque

    private fun begin(mode: Mode) {
        if (mode == Mode.SCREEN && !foreign.latin) {
            toast("El texto de la pantalla solo se puede leer en idiomas con alfabeto latino (inglés, francés, alemán…). Cambia «Idioma que quiero traducir».")
            return
        }
        if (mode == Mode.LOUD && Prefs.receiver(this).code == mine.code) {
            toast("El idioma del receptor debe ser distinto a «Mi idioma». Cámbialo en la tarjeta del altavoz.")
            return
        }
        pending = mode
        if (!Settings.canDrawOverlays(this)) {
            toast("Activa «Mostrar sobre otras apps» para esta app y vuelve a elegir la opción.")
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            continueAfterNotifications()
        }
    }

    private fun continueAfterNotifications() {
        when (pending) {
            Mode.SCREEN -> askScreenCapture()
            Mode.MIC, Mode.SUBS, Mode.LOUD -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    startMic()
                }
            }
            null -> Unit
        }
    }

    private fun askScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCapture.launch(manager.createScreenCaptureIntent())
    }

    private fun startMic() {
        val action = if (pending == Mode.SUBS) OverlayService.ACTION_START_SUBS else OverlayService.ACTION_START_MIC
        val intent = Intent(this, OverlayService::class.java).setAction(action)
            .putExtra(OverlayService.EXTRA_LOUD, pending == Mode.LOUD)
        ContextCompat.startForegroundService(this, intent)
        moveTaskToBack(true)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
