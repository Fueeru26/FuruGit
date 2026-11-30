package com.furugit.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.furugit.app.App
import org.json.JSONArray

/** Favorit dan daftar terbaru milik Pengelola File (disimpan sebagai daftar path). */
object FileStore {
    private val sp: SharedPreferences
        get() = App.instance.getSharedPreferences("furugit_files", Context.MODE_PRIVATE)

    private fun readList(key: String): MutableList<String> {
        val s = sp.getString(key, "[]") ?: "[]"
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getString(it) }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun writeList(key: String, l: List<String>) {
        sp.edit().putString(key, JSONArray(l).toString()).apply()
    }

    fun favorites(): List<String> = readList("fav")

    fun isFavorite(path: String): Boolean = path in readList("fav")

    /** Menambah atau membuang [path] dari favorit; mengembalikan true bila sekarang menjadi favorit. */
    fun toggleFavorite(path: String): Boolean {
        val l = readList("fav")
        val added = if (l.remove(path)) false else l.add(path)
        writeList("fav", l)
        return added
    }

    fun recents(): List<String> = readList("recent")

    fun addRecent(path: String) {
        val l = readList("recent")
        l.remove(path)
        l.add(0, path)
        writeList("recent", l.take(30))
    }

    fun clearRecents() = writeList("recent", emptyList())
}
