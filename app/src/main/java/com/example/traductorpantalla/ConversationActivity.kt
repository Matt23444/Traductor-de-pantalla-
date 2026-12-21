package com.example.traductorpantalla

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Conversación entre dos personas. Cada una toca su botón, habla en su idioma
 * y la app muestra y dice la traducción en el idioma de la otra.
 */
class ConversationActivity : ComponentActivity() {

    private lateinit var row: LangRow
    private lateinit var speaker: Speaker
    private lateinit var chat: LinearLayout
    private lateinit var status: TextView
    private lateinit var btnMine: Button
    private lateinit var btnOther: Button
    private lateinit var btnSpeak: Button

    private var recognizer: SpeechRecognizer? = null
    private var listeningSide = 0       // 0 = nadie, 1 = yo, 2 = la otra persona
    private var pendingSide = 0
    private var tagIdx = 0
    private var speakOn = true

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && pendingSide != 0) startListening(pendingSide)
            else Ui.toast(this, "Sin permiso de micrófono no se puede usar esta opción.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val col = Ui.page(this, "💬 Conversación", "Cada persona toca su botón y habla. La app traduce para la otra.")

        row = LangRow(this, Prefs.mine(this), Prefs.foreign(this)) { updateButtons() }
        col.addView(row.view)

        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(chat, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@ConversationActivity, 8) })

        status = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6B7280"))
            setPadding(0, Ui.dp(this@ConversationActivity, 10), 0, Ui.dp(this@ConversationActivity, 4))
        }
        col.addView(status)

        btnMine = Ui.button(this, "", "#2563EB") { onTap(1) }
        btnOther = Ui.button(this, "", "#DB2777") { onTap(2) }
        btnSpeak = Ui.button(this, "", "#6B7280") {
            speakOn = !speakOn
            updateButtons()
        }
        col.addView(btnMine, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64)
        ))
        col.addView(btnOther, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64)
        ).apply { topMargin = Ui.dp(this@ConversationActivity, 8) })
        col.addView(btnSpeak, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@ConversationActivity, 8) })
        updateButtons()
    }

    private fun updateButtons() {
        btnMine.text = if (listeningSide == 1) "🛑 Escuchando… (toca para cancelar)"
        else "🎤 Yo hablo (${row.from.name})"
        btnOther.text = if (listeningSide == 2) "🛑 Escuchando… (toca para cancelar)"
        else "🎤 Habla la otra persona (${row.to.name})"
        btnSpeak.text = if (speakOn) "🔊 Leer la traducción en voz alta: sí" else "🔇 Leer la traducción en voz alta: no"
    }

    // ---------------------------------------------------------------- Escuchar

    private fun onTap(side: Int) {
        if (listeningSide == side) {
            cancelListening()
            status.text = ""
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSide = side
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startListening(side)
        }
    }

    private fun speechLang(side: Int): Lang = if (side == 1) row.from else row.to
    private fun targetLang(side: Int): Lang = if (side == 1) row.to else row.from

    private fun startListening(side: Int) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Ui.toast(this, "Este teléfono no tiene reconocimiento de voz disponible.")
            return
        }
        speaker.stop()
        cancelListening()
        listeningSide = side
        tagIdx = 0
        updateButtons()
        listen()
    }

    private fun listen() {
        val side = listeningSide
        if (side == 0) return
        val tags = speechLang(side).tags
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tags[tagIdx.coerceAtMost(tags.size - 1)])
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            status.text = "No pude iniciar el micrófono."
            finishListening()
        }
    }

    private fun cancelListening() {
        try {
            recognizer?.cancel()
        } catch (e: Exception) {
            // ya estaba detenido
        }
        finishListening()
    }

    private fun finishListening() {
        listeningSide = 0
        updateButtons()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            status.text = "🎙️ Habla ahora (${speechLang(listeningSide).name})…"
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            status.text = "Procesando…"
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) status.text = "Oyendo: $t"
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onResults(results: Bundle?) {
            val side = listeningSide
            val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
            finishListening()
            if (side == 0) return
            if (said.isNullOrEmpty()) {
                status.text = "No te escuché. Toca el botón y vuelve a intentar."
            } else {
                translate(side, said)
            }
        }

        override fun onError(error: Int) {
            if (listeningSide == 0) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    status.text = "No te escuché. Toca el botón y habla más cerca del micrófono."
                    finishListening()
                }

                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    val tags = speechLang(listeningSide).tags
                    if (tagIdx < tags.size - 1) {
                        tagIdx++
                        resetRecognizer()
                        listen()
                    } else {
                        status.text = "El reconocimiento de voz no tiene ese idioma instalado."
                        finishListening()
                    }
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    status.text = "Sin internet: el reconocimiento de voz lo necesita."
                    finishListening()
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    status.text = "Falta el permiso del micrófono."
                    finishListening()
                }

                else -> {
                    status.text = "Error del micrófono (código $error). Inténtalo de nuevo."
                    resetRecognizer()
                    finishListening()
                }
            }
        }
    }

    private fun resetRecognizer() {
        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            // ya estaba liberado
        }
        recognizer = null
    }

    // ---------------------------------------------------------------- Traducir y mostrar

    private fun translate(side: Int, said: String) {
        val from = speechLang(side)
        val to = targetLang(side)
        status.text = "Traduciendo…"
        TranslatorHub.translate(from.code, to.code, said, { r ->
            status.text = ""
            addBubble(said, r, side == 1)
            History.add(this, said, r, from.code, to.code)
            if (speakOn) speaker.speak(r, to)
        }, { m ->
            status.text = m
        })
    }

    private fun addBubble(original: String, translated: String, mine: Boolean) {
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ConversationActivity, 12), Ui.dp(this@ConversationActivity, 8), Ui.dp(this@ConversationActivity, 12), Ui.dp(this@ConversationActivity, 8))
            background = Ui.rounded(if (mine) "#DBEAFE" else "#FCE7F3", 14, this@ConversationActivity)
        }
        bubble.addView(TextView(this).apply {
            text = original
            textSize = 13f
            setTextColor(Color.parseColor("#6B7280"))
        })
        bubble.addView(TextView(this).apply {
            text = translated
            textSize = 18f
            setTextColor(Color.parseColor("#111827"))
            setTextIsSelectable(true)
        })
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = if (mine) Gravity.START else Gravity.END
            topMargin = Ui.dp(this@ConversationActivity, 6)
            if (mine) marginEnd = Ui.dp(this@ConversationActivity, 40) else marginStart = Ui.dp(this@ConversationActivity, 40)
        }
        chat.addView(bubble, lp)
        (chat.parent?.parent as? ScrollView)?.post { (chat.parent?.parent as? ScrollView)?.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        resetRecognizer()
        speaker.shutdown()
        super.onDestroy()
    }
}
