package com.example.traductorpantalla

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Lee un texto en voz alta en el idioma indicado. */
class Speaker(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null
    private var onDone: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        handler.post { onDone?.invoke() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handler.post { onDone?.invoke() }
                    }
                })
                ready = true
                pending?.invoke()
                pending = null
            } else {
                Ui.toast(context, "No se pudo iniciar la voz del teléfono.")
            }
        }
    }

    fun speak(text: String, lang: Lang, done: (() -> Unit)? = null) {
        val action: () -> Unit = {
            val engine = tts
            var ok = false
            if (engine != null) {
                for (loc in lang.locales) {
                    if (engine.setLanguage(loc) >= TextToSpeech.LANG_AVAILABLE) {
                        ok = true
                        break
                    }
                }
            }
            if (!ok || engine == null) {
                Ui.toast(context, "No hay voz de ${lang.name} instalada (Ajustes > Idioma > Salida de texto a voz).")
                done?.invoke()
            } else {
                onDone = done
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "voz")
            }
        }
        if (ready) action() else pending = { action() }
    }

    fun stop() {
        onDone = null
        tts?.stop()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
