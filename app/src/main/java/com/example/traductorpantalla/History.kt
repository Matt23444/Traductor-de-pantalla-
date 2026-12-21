package com.example.traductorpantalla

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Entry(
    val id: Long,
    val src: String,
    val dst: String,
    val srcLang: String,
    val dstLang: String,
    val fav: Boolean
)

/** Historial y favoritos, guardados en el teléfono. */
object History {
    private const val KEY = "history"
    private const val MAX = 300

    private fun sp(c: Context) = c.getSharedPreferences("traductor_historial", Context.MODE_PRIVATE)

    fun all(c: Context): MutableList<Entry> {
        val out = mutableListOf<Entry>()
        try {
            val arr = JSONArray(sp(c).getString(KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Entry(
                        o.getLong("id"), o.getString("src"), o.getString("dst"),
                        o.getString("sl"), o.getString("dl"), o.optBoolean("fav", false)
                    )
                )
            }
        } catch (e: Exception) {
            // historial dañado: se empieza de cero
        }
        return out
    }

    private fun save(c: Context, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(
                JSONObject().put("id", e.id).put("src", e.src).put("dst", e.dst)
                    .put("sl", e.srcLang).put("dl", e.dstLang).put("fav", e.fav)
            )
        }
        sp(c).edit().putString(KEY, arr.toString()).apply()
    }

    /** Agrega al principio. Si ya existía la misma traducción, la sube y conserva el favorito. */
    fun add(c: Context, src: String, dst: String, srcLang: String, dstLang: String): Long {
        if (src.isBlank() || dst.isBlank()) return -1
        val list = all(c)
        val old = list.firstOrNull {
            it.src == src && it.dst == dst && it.srcLang == srcLang && it.dstLang == dstLang
        }
        if (old != null) list.remove(old)
        val e = Entry(old?.id ?: System.currentTimeMillis(), src, dst, srcLang, dstLang, old?.fav ?: false)
        list.add(0, e)
        while (list.size > MAX) {
            val idx = list.indexOfLast { !it.fav }
            if (idx < 0) break
            list.removeAt(idx)
        }
        save(c, list)
        return e.id
    }

    fun isFav(c: Context, id: Long): Boolean = all(c).firstOrNull { it.id == id }?.fav ?: false

    fun setFav(c: Context, id: Long, fav: Boolean) {
        save(c, all(c).map { if (it.id == id) it.copy(fav = fav) else it })
    }

    fun delete(c: Context, id: Long) {
        save(c, all(c).filter { it.id != id })
    }

    fun clear(c: Context, keepFavs: Boolean) {
        save(c, if (keepFavs) all(c).filter { it.fav } else emptyList())
    }
}
