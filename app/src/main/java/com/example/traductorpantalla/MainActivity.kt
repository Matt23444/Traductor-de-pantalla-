package com.example.traductorpantalla

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Sigue aunque el permiso se niegue: la app funciona igual.
            askMicrophoneThenCapture()
        }

    private val microphonePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Sin micrófono la lente funciona igual; solo no aparece el botón 🎤.
            askScreenCapture()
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
                Toast.makeText(this, "No se concedió el permiso de captura de pantalla.", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    private fun buildUi(): LinearLayout {
        val pad = dp(24)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.WHITE)
        }

        val title = TextView(this).apply {
            text = "Traductor de Pantalla"
            textSize = 26f
            setTextColor(Color.parseColor("#111827"))
        }

        val help = TextView(this).apply {
            text = "Traduce del inglés al español lo que aparece en tu pantalla.\n\n" +
                "1. Pulsa «Iniciar traductor».\n" +
                "2. Cuando el sistema lo pida, permite la captura y elige «Toda la pantalla».\n" +
                "3. Aparecerá un recuadro azul (la lente). Arrástralo sobre el texto en inglés y déjalo quieto un instante.\n" +
                "4. Sobre el texto aparecerá una ventana con la traducción al español.\n\n" +
                "• Botón AUTO (arriba a la izquierda): traduce de forma continua, verde = activado. El botón azul de al lado cambia la velocidad (0,5 / 1 / 1,5 / 3 segundos).\n" +
                "• Esquina inferior derecha ◢: cambia el tamaño de la lente.\n" +
                "• Esquina superior derecha ✕: cierra el traductor.\n" +
                "• Círculo flotante 🎤 (puedes moverlo): tócalo y habla en español; tras una pausa dirá tu frase en inglés en voz alta. Rojo = escuchando, azul = traduciendo. Tócalo otra vez para apagarlo.\n\n" +
                "La primera vez se descarga el idioma (unos 30 MB), así que necesitas internet. Después funciona sin conexión."
            textSize = 16f
            setTextColor(Color.parseColor("#374151"))
            setPadding(0, dp(16), 0, dp(24))
        }

        val start = Button(this).apply {
            text = "Iniciar traductor"
            setOnClickListener { onStartClicked() }
        }

        root.addView(title)
        root.addView(help)
        root.addView(start)
        return root
    }

    private fun onStartClicked() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Activa «Mostrar sobre otras apps» para esta app y vuelve a pulsar el botón.",
                Toast.LENGTH_LONG
            ).show()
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
            askMicrophoneThenCapture()
        }
    }

    private fun askMicrophoneThenCapture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            askScreenCapture()
        }
    }

    private fun askScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCapture.launch(manager.createScreenCaptureIntent())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
