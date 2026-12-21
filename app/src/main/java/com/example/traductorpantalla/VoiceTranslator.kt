package com.example.traductorpantalla

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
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
import android.view.View
import android.view.WindowManager
import android.widget.TextView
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
    private val windowManager: WindowManager,
    private val loud: Boolean = false,
    private val onClose: () -> Unit = {}
) {

    private enum class State { IDLE, LISTENING, WORKING }

    private val handler = Handler(Looper.getMainLooper())
    private val mine = Prefs.mine(context)        // lo que hablas
    private val foreign = if (loud) Prefs.receiver(context) else Prefs.foreign(context)  // lo que se dice en voz alta
    private val translator: Translator = TranslatorHub.get(mine.code, foreign.code)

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

    /** Idiomas de reconocimiento a probar, en orden, si el teléfono no tiene el primero. */
    private val langs = mine.tags
    private var langIdx = 0
    private var ttsInstallAsked = false

    private var statusView: TextView? = null
    private val hideStatus = Runnable { statusView?.visibility = View.GONE }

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
        var longPressed = false
        val slop = dp(8)
        val longPress = Runnable {
            longPressed = true
            onClose()
        }
        tv.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = p.x
                    startY = p.y
                    moved = false
                    longPressed = false
                    handler.postDelayed(longPress, 900)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        handler.removeCallbacks(longPress)
                    }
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
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    if (!moved && !longPressed) toggle()
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
            }
            true
        }

        try {
            windowManager.addView(tv, p)
            status(if (loud) "🔊 Habla y saldrá en voz alta en ${foreign.name}. Toca el 🎤; mantenlo presionado para cerrar." else "Toca el 🎤 para hablar. Mantenlo presionado para cerrarlo.")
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
        langIdx = 0
        status("Preparando micrófono…", true)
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
        handler.postDelayed(hideStatus, 6000)
    }

    // ---------------------------------------------------------------- Escuchar (español)

    private fun listen() {
        if (!active) return
        val rec = recognizer ?: createRecognizer() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langs[langIdx])
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        setState(State.LISTENING)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            status("No pude iniciar el micrófono: ${e.javaClass.simpleName}")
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
        override fun onReadyForSpeech(params: Bundle?) {
            status("🎙️ Habla ahora…", true)
        }

        override fun onBeginningOfSpeech() {
            status("Te escucho…", true)
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            status("Procesando lo que dijiste…", true)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!t.isNullOrBlank()) status("Oyendo: $t", true)
        }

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
                status("Dijiste: $said", true)
                translateAndSpeak(said)
            }
        }

        override fun onError(error: Int) {
            if (!active) return
            when (error) {
                // Silencio o no entendió: sigue escuchando.
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    status("No te escuché. Habla más cerca del micrófono…", true)
                    handler.postDelayed({ listen() }, 300)
                }

                // El español pedido no está disponible: prueba con otra variante.
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (langIdx < langs.size - 1) {
                        langIdx++
                        status("Probando español (${langs[langIdx]})…", true)
                        resetRecognizer()
                        handler.postDelayed({ listen() }, 500)
                    } else {
                        status("El reconocimiento de voz de Google no tiene español. Instala el idioma en Ajustes > Idioma > Voz.")
                        stop()
                    }
                }

                // Ocupado, error de audio o servicio desconectado: reinicia el reconocedor, con límite.
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> {
                    if (++retries > 5) {
                        status("El micrófono no responde (código $error). Cierra otras apps que lo usen e inténtalo de nuevo.")
                        stop()
                    } else {
                        status("Reiniciando micrófono (código $error)…", true)
                        resetRecognizer()
                        handler.postDelayed({ listen() }, if (error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS) 2000 else 700)
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    status("Falta el permiso del micrófono. Actívalo en Ajustes de la app.")
                    stop()
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    status("Sin internet: el reconocimiento de voz lo necesita (código $error).")
                    stop()
                }

                else -> {
                    status("Error del micrófono (código $error).")
                    stop()
                }
            }
        }
    }

    // ---------------------------------------------------------------- Traducir y hablar (inglés)

    private fun translateAndSpeak(spanish: String) {
        setState(State.WORKING)
        status("Traduciendo… (la primera vez descarga el idioma, necesita internet)", true)
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                translator.translate(spanish)
                    .addOnSuccessListener { english ->
                        if (!active) return@addOnSuccessListener
                        status("🔁 $english", true)
                        History.add(context, spanish, english, mine.code, foreign.code)
                        speak(english)
                    }
                    .addOnFailureListener {
                        if (active) {
                            status("No pude traducir lo que dijiste.")
                            listen()
                        }
                    }
            }
            .addOnFailureListener {
                if (active) {
                    status("Falta descargar el idioma de traducción. Conéctate a internet e inténtalo de nuevo.")
                    stop()
                }
            }
    }

    private fun initTts() {
        if (tts != null) return
        tts = TextToSpeech(context) { initStatus ->
            val engine = tts
            if (initStatus != TextToSpeech.SUCCESS || engine == null) {
                ttsReady = false
                return@TextToSpeech
            }
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            ttsReady = false
            for (loc in foreign.locales) {
                if (engine.setLanguage(loc) >= TextToSpeech.LANG_AVAILABLE) {
                    ttsReady = true
                    break
                }
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    handler.post { afterSpeech() }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handler.post {
                        status("Error al reproducir la voz.")
                        afterSpeech()
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    handler.post {
                        status("Error al reproducir la voz (código $errorCode).")
                        afterSpeech()
                    }
                }
            })
        }
    }

    private var savedVolume = -1

    /** Modo altavoz: sube el volumen multimedia al máximo y avisa si hay auriculares conectados. */
    private fun prepareLoud() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (savedVolume < 0) savedVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        val headset = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (headset) status("🎧 Hay auriculares conectados: la voz saldrá por ellos. Desconéctalos para usar el altavoz.", true)
    }

    private fun restoreVolume() {
        if (savedVolume < 0) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
        savedVolume = -1
    }

    private fun speak(english: String) {
        if (loud) prepareLoud()
        val engine = tts
        if (engine == null || !ttsReady) {
            status("No hay voz de ${foreign.name} instalada. Te abro la instalación de voces.")
            if (!ttsInstallAsked) {
                ttsInstallAsked = true
                try {
                    context.startActivity(
                        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (e: Exception) {
                    // el teléfono no tiene esa pantalla
                }
            }
            stop()
            return
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio != null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            status("🔇 El volumen multimedia está en 0. Súbelo para oír la voz.", true)
        }
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, 20_000L)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
        }
        val result = engine.speak(english, TextToSpeech.QUEUE_FLUSH, params, "voz_en")
        if (result == TextToSpeech.ERROR) {
            status("La voz en inglés no pudo empezar.")
            afterSpeech()
        }
    }

    /** Se espera a que termine de hablar para no escuchar la propia voz en inglés. */
    private fun afterSpeech() {
        handler.removeCallbacks(watchdog)
        if (active) handler.postDelayed({ listen() }, 400)
    }

    // ---------------------------------------------------------------- Cierre

    fun destroy() {
        stop()
        restoreVolume()
        resetRecognizer()
        tts?.shutdown()
        tts = null
        bubble?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        bubble = null
        handler.removeCallbacksAndMessages(null)
        statusView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        statusView = null
    }

    // ---------------------------------------------------------------- Cartel de estado

    /** Muestra arriba de la pantalla qué está pasando. Con persist=true no se oculta solo. */
    private fun status(message: String, persist: Boolean = false) {
        val tv = statusView ?: createStatusView() ?: return
        tv.text = message
        tv.visibility = View.VISIBLE
        handler.removeCallbacks(hideStatus)
        if (!persist) handler.postDelayed(hideStatus, 5000)
    }

    private fun toast(message: String) = status(message)

    private fun createStatusView(): TextView? {
        val tv = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            maxLines = 4
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#E6222233"))
            }
            maxWidth = (if (screenW > 0) screenW else dp(360)) - dp(40)
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(56)
        }
        return try {
            windowManager.addView(tv, p)
            statusView = tv
            tv
        } catch (e: Exception) {
            null
        }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
