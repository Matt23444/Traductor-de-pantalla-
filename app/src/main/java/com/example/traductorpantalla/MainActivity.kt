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
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Menú principal: el usuario elige qué traductor quiere, de forma independiente.
 *  - Pantalla: lee el texto en inglés de la pantalla y lo muestra en español.
 *  - Micrófono: escucha en español y dice la frase en inglés en voz alta.
 */
class MainActivity : ComponentActivity() {

    private enum class Mode { SCREEN, MIC }

    /** Qué opción pidió el usuario; se recuerda mientras se piden los permisos. */
    private var pending: Mode? = null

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
            setPadding(0, dp(4), 0, dp(20))
        })

        column.addView(
            optionCard(
                emoji = "📺",
                title = "Traducir pantalla",
                subtitle = "Inglés → español",
                description = "Mueve una lente sobre cualquier texto en inglés y aparece la traducción " +
                    "encima. Tiene modo AUTO (traduce de forma continua) y selector de velocidad.",
                buttonText = "Abrir traductor de pantalla",
                color = "#2563EB"
            ) { begin(Mode.SCREEN) }
        )
        column.addView(
            optionCard(
                emoji = "🎤",
                title = "Traducir con micrófono",
                subtitle = "Español → inglés en voz alta",
                description = "Habla en español y, tras una pausa, la app dice tu frase en inglés. " +
                    "Aparece un círculo 🎤 flotante: tócalo para hablar y mantenlo presionado para cerrarlo.",
                buttonText = "Abrir traductor de micrófono",
                color = "#DB2777"
            ) { begin(Mode.MIC) }
        )

        column.addView(Button(this).apply {
            text = "Detener todo"
            isAllCaps = false
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
                toast("Traductores detenidos.")
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        column.addView(TextView(this).apply {
            text = "La primera vez se descarga el idioma (unos 30 MB), así que necesitas internet. " +
                "El reconocimiento de voz también necesita conexión. Puedes usar las dos opciones a la vez."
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
            Mode.MIC -> {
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
        val intent = Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START_MIC)
        ContextCompat.startForegroundService(this, intent)
        moveTaskToBack(true)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
