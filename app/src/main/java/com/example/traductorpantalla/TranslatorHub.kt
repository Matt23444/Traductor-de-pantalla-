package com.example.traductorpantalla

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

/** Traductores en el dispositivo, compartidos por toda la app (uno por par de idiomas). */
object TranslatorHub {
    private val cache = HashMap<String, Translator>()

    fun get(src: String, dst: String): Translator = cache.getOrPut("$src>$dst") {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(dst)
                .build()
        )
    }

    /** Descarga el idioma por adelantado (solo la primera vez, necesita internet). */
    fun prepare(src: String, dst: String) {
        if (src == dst) return
        get(src, dst).downloadModelIfNeeded(DownloadConditions.Builder().build())
    }

    fun translate(
        src: String,
        dst: String,
        text: String,
        onOk: (String) -> Unit,
        onFail: (String) -> Unit
    ) {
        if (src == dst) {
            onOk(text)
            return
        }
        val t = get(src, dst)
        t.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                t.translate(text)
                    .addOnSuccessListener { result -> onOk(result) }
                    .addOnFailureListener { onFail("No pude traducir el texto.") }
            }
            .addOnFailureListener {
                onFail("Falta descargar el idioma. Conéctate a internet e inténtalo de nuevo.")
            }
    }
}
