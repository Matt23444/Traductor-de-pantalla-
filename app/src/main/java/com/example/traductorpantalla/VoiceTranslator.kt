package com.example.traductorpantalla

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import kotlin.math.abs

/**
 * Botón flotante 🎤. Al tocarlo escucha en español; cuando haces una pausa, traduce lo que
 * dijiste al inglés y lo dice en voz alta. Luego vuelve a escuchar, hasta que lo toques otra vez.
 *
 * Gris = apagado, rojo = escuchando, azul = traduciendo / hablando.
 */
class VoiceTranslator(
    private val context: Context,
    private val windowManager: WindowManager
) {

    private enum class State { IDLE, LISTENING, WORKING }

    private val handler = Handler(Looper.getMainLooper())
    private val translator: Translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.SPANISH)
            .setTargetLanguage(TranslateLanguage.ENGLISH)
            .build()
    )

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var bubble: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var screenW = 0
    private var screenH = 0

    private var active = false
    private var state = State.IDLE
    private var retries = 0

    /** Si la voz no termina de sonar (o no avisa), vuelve a escuchar de todos modos. */
    private val watchdog = Runnable {
        if (active && state == State.WORKING) listen()
    }

    // ---------------------------------------------------------------- Botón flotante

    fun show(screenW: Int, screenH: Int) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Sin permiso de micrófono: no se mostrará el botón 🎤.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            toast("Este teléfono no tiene reconocimiento de voz disponible.")
            return
        }
        this.screenW = screenW
        this.screenH = screenH

        initTts()

        val size = dp(52)
        val p = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - size - dp(8)
            y = screenH / 3
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        params = p

        val tv = TextView(context).apply {
            text = "🎤"
            textSize = 22f
            gravity = Gravity.CENTER
        }
        bubble = tv
        setState(State.IDLE)

        // Arrastrar para mover; un toque corto enciende o apaga.
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val slop = dp(8)
        tv.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = p.x
                    startY = p.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        p.x = (startX + dx.toInt()).coerceIn(0, (this.screenW - p.width).coerceAtLeast(0))
                        p.y = (startY + dy.toInt()).coerceIn(0, (this.screenH - p.height).coerceAtLeast(0))
                        try {
                            windowManager.updateViewLayout(tv, p)
                        } catch (e: Exception) {
                            // la vista ya no estaba en pantalla
                        }
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) toggle()
            }
            true
        }

        try {
            windowManager.addView(tv, p)
        } catch (e: Exception) {
            bubble = null
        }
    }

    fun onScreenChanged(screenW: Int, screenH: Int) {
        this.screenW = screenW
        this.screenH = screenH
        val tv = bubble ?: return
        val p = params ?: return
        p.x = p.x.coerceIn(0, (screenW - p.width).coerceAtLeast(0))
        p.y = p.y.coerceIn(0, (screenH - p.height).coerceAtLeast(0))
        try {
            windowManager.updateViewLayout(tv, p)
        } catch (e: Exception) {
            // la vista ya no estaba en pantalla
        }
    }

    private fun setState(newState: State) {
        state = newState
        val color = when (newState) {
            State.IDLE -> "#CC6B7280"
            State.LISTENING -> "#CCDC2626"
            State.WORKING -> "#CC3B82F6"
        }
        bubble?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(color))
        }
    }

    // ---------------------------------------------------------------- Encender / apagar

    private fun toggle() {
        if (active) stop() else start()
    }

    private fun start() {
        active = true
        retries = 0
        // Descarga el idioma por adelantado (solo la primera vez, necesita internet).
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
        listen()
    }

    private fun stop() {
        active = false
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
        } catch (e: Exception) {
            // ya estaba detenido
        }
        tts?.stop()
        setState(State.IDLE)
    }

    // ---------------------------------------------------------------- Escuchar (español)

    private fun listen() {
        if (!active) return
        val rec = recognizer ?: createRecognizer() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        setState(State.LISTENING)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            toast("No pude iniciar el micrófono.")
            stop()
        }
    }

    private fun createRecognizer(): SpeechRecognizer? {
        val rec = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            null
        }
        if (rec == null) {
            toast("No pude iniciar el reconocimiento de voz.")
            stop()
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

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onResults(results: Bundle?) {
            if (!active) return
            val said = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (said.isNullOrEmpty()) {
                handler.postDelayed({ listen() }, 300)
            } else {
                retries = 0
                translateAndSpeak(said)
            }
        }

        override fun onError(error: Int) {
            if (!active) return
            when (error) {
                // Silencio o no entendió: sigue escuchando.
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> handler.postDelayed({ listen() }, 300)

                // Ocupado o error interno: reinicia el reconocedor, con límite de intentos.
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> {
                    if (++retries > 5) {
                        toast("El reconocimiento de voz no responde. Inténtalo de nuevo.")
                        stop()
                    } else {
                        resetRecognizer()
                        handler.postDelayed({ listen() }, 700)
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    toast("Falta el permiso del micrófono.")
                    stop()
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    toast("No hay conexión para reconocer la voz.")
                    stop()
                }

                else -> {
                    toast("Error del micrófono (código $error).")
                    stop()
                }
            }
        }
    }

    // ---------------------------------------------------------------- Traducir y hablar (inglés)

    private fun translateAndSpeak(spanish: String) {
        setState(State.WORKING)
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                translator.translate(spanish)
                    .addOnSuccessListener { english ->
                        if (!active) return@addOnSuccessListener
                        toast(english)
                        speak(english)
                    }
                    .addOnFailureListener {
                        if (active) {
                            toast("No pude traducir lo que dijiste.")
                            listen()
                        }
                    }
            }
            .addOnFailureListener {
                if (active) {
                    toast("Falta descargar el idioma. Conéctate a internet e inténtalo de nuevo.")
                    stop()
                }
            }
    }

    private fun initTts() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.US)
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        handler.post { afterSpeech() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handler.post { afterSpeech() }
                    }
                })
            }
        }
    }

    private fun speak(english: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            toast("La voz en inglés no está disponible en este teléfono.")
            stop()
            return
        }
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, 20_000L)
        engine.speak(english, TextToSpeech.QUEUE_FLUSH, null, "voz_en")
    }

    /** Se espera a que termine de hablar para no escuchar la propia voz en inglés. */
    private fun afterSpeech() {
        handler.removeCallbacks(watchdog)
        if (active) handler.postDelayed({ listen() }, 400)
    }

    // ---------------------------------------------------------------- Cierre

    fun destroy() {
        stop()
        resetRecognizer()
        tts?.shutdown()
        tts = null
        translator.close()
        bubble?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        bubble = null
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
