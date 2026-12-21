package com.example.traductorpantalla

import android.content.Context
import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

/**
 * Un idioma soportado.
 * [tags] son las variantes para reconocimiento de voz y voz sintética, en orden de preferencia.
 * [latin] indica si usa alfabeto latino (el OCR de la app solo lee ese tipo de texto).
 */
data class Lang(val code: String, val name: String, val tags: List<String>, val latin: Boolean) {
    val locales: List<Locale> get() = tags.map { Locale.forLanguageTag(it) }
}

object Langs {
    val all: List<Lang> = listOf(
        Lang(TranslateLanguage.SPANISH, "Español", listOf("es-AR", "es-ES", "es"), true),
        Lang(TranslateLanguage.ENGLISH, "Inglés", listOf("en-US", "en-GB", "en"), true),
        Lang(TranslateLanguage.FRENCH, "Francés", listOf("fr-FR", "fr"), true),
        Lang(TranslateLanguage.PORTUGUESE, "Portugués", listOf("pt-BR", "pt-PT", "pt"), true),
        Lang(TranslateLanguage.ITALIAN, "Italiano", listOf("it-IT", "it"), true),
        Lang(TranslateLanguage.GERMAN, "Alemán", listOf("de-DE", "de"), true),
        Lang(TranslateLanguage.JAPANESE, "Japonés", listOf("ja-JP", "ja"), false),
        Lang(TranslateLanguage.KOREAN, "Coreano", listOf("ko-KR", "ko"), false),
        Lang(TranslateLanguage.CHINESE, "Chino", listOf("zh-CN", "zh"), false),
        Lang(TranslateLanguage.RUSSIAN, "Ruso", listOf("ru-RU", "ru"), false)
    )

    fun byCode(code: String?): Lang = all.firstOrNull { it.code == code } ?: all[0]
}

/** Idiomas elegidos en el menú: «mi idioma» y «el idioma que quiero traducir». */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("traductor", Context.MODE_PRIVATE)

    fun mine(c: Context): Lang =
        Langs.byCode(sp(c).getString("mine", TranslateLanguage.SPANISH))

    fun foreign(c: Context): Lang =
        Langs.byCode(sp(c).getString("foreign", TranslateLanguage.ENGLISH))

    /** Idioma del receptor (la persona que escucha por el altavoz). */
    fun receiver(c: Context): Lang =
        Langs.byCode(sp(c).getString("receiver", TranslateLanguage.ENGLISH))

    fun setReceiver(c: Context, lang: Lang) {
        sp(c).edit().putString("receiver", lang.code).apply()
    }

    fun set(c: Context, mine: Lang, foreign: Lang) {
        sp(c).edit().putString("mine", mine.code).putString("foreign", foreign.code).apply()
    }
}
