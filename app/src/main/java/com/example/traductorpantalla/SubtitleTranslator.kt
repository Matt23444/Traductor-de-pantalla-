package com.example.traductorpantalla

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Subtítulos en vivo: escucha con el micrófono el audio que suena (un video, una serie, una persona)
 * en el idioma extranjero y muestra abajo, en pantalla, la traducción a tu idioma.
 * Funciona mejor con el sonido por los parlantes (no con auriculares) y volumen medio/alto.
 */
class SubtitleTranslator(
    private val context: Context,
    private val windowManager: WindowManager,
    private var screenW: Int,
    private var screenH: Int,
    private val onClose: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val foreign = Prefs.foreign(context)   // lo que suena
    private val mine = Prefs.mine(context)         // en lo que se lee

    private var recognizer: SpeechRecognizer? = null
    private var bar: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var origView: TextView? = null
    private var transView: TextView? = null
    private var pauseButton: TextView? = null

    private var active = false
    private var paused = false
    private var tagIdx = 0
    private var retries = 0
    private var latest = ""
    private var lastShown = ""
    private var translating = false

    private val clearRunnable = Runnable {
        latest = ""
        lastShown = ""
        origView?.text = ""
        transView?.text = "🎧 Escuchando…"
    }

    fun show() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Ui.toast(context, "Sin permiso de micrófono no se pueden mostrar los subtítulos.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Ui.toast(context, "Este teléfono no tiene reconocimiento de voz disponible.")
            return
        }
        TranslatorHub.prepare(foreign.code, mine.code)

        val pad = Ui.dp(context, 10)
        val orig = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#B8C0CC"))
            maxLines = 2
        }
        val trans = TextView(context).apply {
            text = "🎧 Escuchando ${foreign.name.lowercase()}…"
            textSize = 18f
            setTextColor(Color.WHITE)
            maxLines = 4
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(orig)
            addView(trans)
        }
        val pause = TextView(context).apply {
            text = "⏸"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(pad, 0, pad, 0)
            setOnClickListener { togglePause() }
        }
        val close = TextView(context).apply {
            text = "✕"
            textSize = 22f
            setTextColor(Color.parseColor("#FCA5A5"))
            gravity = Gravity.CENTER
            setPadding(pad, 0, pad, 0)
            setOnClickListener { onClose() }
        }
        val barView = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 14), pad, Ui.dp(context, 4), pad)
            background = Ui.rounded("#E6101828", 16, context)
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(pause)
            addView(close)
        }
        val p = WindowManager.LayoutParams(
            width(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = Ui.dp(context, 80)
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            windowManager.addView(barView, p)
        } catch (e: Exception) {
            Ui.toast(context, "No pude mostrar los subtítulos.")
            return
        }
        bar = barView
        params = p
        origView = orig
        transView = trans
        pauseButton = pause
        active = true
        listen()
    }

    private fun width(): Int = (screenW - Ui.dp(context, 24)).coerceAtLeast(Ui.dp(context, 200))

    fun onScreenChanged(w: Int, h: Int) {
        screenW = w
        screenH = h
        val v = bar ?: return
        val p = params ?: return
        p.width = width()
        try {
            windowManager.updateViewLayout(v, p)
        } catch (e: Exception) {
            // la vista ya no estaba en pantalla
        }
    }

    private fun togglePause() {
        paused = !paused
        pauseButton?.text = if (paused) "▶" else "⏸"
        if (paused) {
            try {
                recognizer?.cancel()
            } catch (e: Exception) {
                // ya estaba detenido
            }
            transView?.text = "⏸ En pausa"
        } else {
            transView?.text = "🎧 Escuchando…"
            listen()
        }
    }

    // ---------------------------------------------------------------- Escuchar sin parar

    private fun listen() {
        if (!active || paused) return
        val rec = recognizer ?: createRecognizer() ?: return
        val tags = foreign.tags
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tags[tagIdx.coerceAtMost(tags.size - 1)])
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            fail("No pude iniciar el micrófono.")
        }
    }

    private fun createRecognizer(): SpeechRecognizer? {
        val rec = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            null
        }
        if (rec == null) {
            fail("No pude iniciar el reconocimiento de voz.")
            return null
        }
        rec.setRecognitionListener(listener)
        recognizer = rec
        return rec
    }

    private fun resetRecognizer() {
        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            // ya estaba liberado
        }
        recognizer = null
    }

    /** Muestra el motivo un momento y cierra los subtítulos. */
    private fun fail(message: String) {
        transView?.text = message
        active = false
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ onClose() }, 4000)
    }

    private fun heard(text: String) {
        retries = 0
        latest = text
        origView?.text = text
        handler.removeCallbacks(clearRunnable)
        handler.postDelayed(clearRunnable, 7000)
        translateLatest()
    }

    private fun translateLatest() {
        if (translating || latest.isEmpty() || latest == lastShown) return
        val src = latest
        translating = true
        TranslatorHub.translate(foreign.code, mine.code, src, { r ->
            translating = false
            lastShown = src
            if (active) {
                transView?.text = r
                translateLatest()   // por si llegó una frase más nueva mientras se traducía
            }
        }, { m ->
            translating = false
            if (active) transView?.text = m
        })
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) heard(t.trim())
        }

        override fun onResults(results: Bundle?) {
            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) heard(t.trim())
            handler.postDelayed({ listen() }, 150)
        }

        override fun onError(error: Int) {
            if (!active || paused) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> handler.postDelayed({ listen() }, 150)

                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (tagIdx < foreign.tags.size - 1) {
                        tagIdx++
                        resetRecognizer()
                        handler.postDelayed({ listen() }, 300)
                    } else {
                        fail("El reconocimiento de voz no tiene ${foreign.name} instalado.")
                    }
                }

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> {
                    if (++retries > 6) {
                        fail("El micrófono no responde (código $error).")
                    } else {
                        resetRecognizer()
                        handler.postDelayed({ listen() }, if (error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS) 2000 else 700)
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Falta el permiso del micrófono.")

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> fail("Sin internet: el reconocimiento de voz lo necesita.")

                else -> fail("Error del micrófono (código $error).")
            }
        }
    }

    fun destroy() {
        active = false
        handler.removeCallbacksAndMessages(null)
        resetRecognizer()
        bar?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        bar = null
    }
}
