package com.furugit.app.core.storage

import com.furugit.app.core.common.GitUserError
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Satu item di Tempat Sampah. Isinya disimpan di [holder]/[name]. */
class TrashItem(val id: String, val name: String, val originalPath: String, val trashedAt: Long, val isDir: Boolean, val size: Long) {
    val holder: File get() = File(TrashBin.dir(), id)
    val file: File get() = File(holder, name)

    /** Sisa hari sebelum dihapus otomatis. */
    fun daysLeft(now: Long = System.currentTimeMillis()): Int = maxOf(0, TrashBin.DAYS - ((now - trashedAt) / 86_400_000L).toInt())
}

/**
 * Tempat Sampah Pengelola File: item dipindah ke folder tersembunyi di penyimpanan utama (pindah instan, bukan
 * salinan) dan dihapus otomatis setelah [DAYS] hari. Daftar item disimpan di index.json di folder itu.
 */
object TrashBin {
    const val NAME = ".FuruGitTrash"
    const val DAYS = 30
    private val lock = Any()

    fun dir(): File = File(FileOps.storageRoot(), NAME)

    private fun indexFile() = File(dir(), "index.json")

    private fun read(): MutableList<TrashItem> = synchronized(lock) {
        val out = ArrayList<TrashItem>()
        val f = indexFile()
        if (!f.isFile) return out
        try {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val it = TrashItem(o.getString("id"), o.getString("name"), o.getString("path"), o.getLong("at"), o.optBoolean("dir"), o.optLong("size"))
                if (it.file.exists()) out.add(it)
            }
        } catch (e: Exception) {
        }
        out
    }

    private fun write(list: List<TrashItem>) = synchronized(lock) {
        dir().mkdirs()
        val arr = JSONArray()
        for (it in list) {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("path", it.originalPath).put("at", it.trashedAt).put("dir", it.isDir).put("size", it.size))
        }
        indexFile().writeText(arr.toString())
    }

    /** Item terbaru lebih dulu. */
    fun list(): List<TrashItem> = read().sortedByDescending { it.trashedAt }

    private fun move(src: File, dst: File) {
        if (src.renameTo(dst)) return
        src.copyRecursively(dst, overwrite = true)
        if (!FileOps.delete(src)) throw GitUserError("Gagal memindahkan " + src.name)
    }

    /** Memindahkan [f] ke Tempat Sampah. */
    fun moveToTrash(f: File): TrashItem {
        val s = FileOps.stats(f)
        val id = java.lang.Long.toString(System.currentTimeMillis(), 36) + "-" + (100..999).random()
        val holder = File(dir(), id)
        if (!holder.mkdirs()) throw GitUserError("Tempat Sampah tidak bisa dibuat.")
        val item = TrashItem(id, f.name, f.absolutePath, System.currentTimeMillis(), f.isDirectory, s.bytes)
        move(f, item.file)
        val all = read()
        all.add(item)
        write(all)
        return item
    }

    /** Mengembalikan item ke lokasi asalnya (diberi akhiran bila namanya sudah dipakai). Mengembalikan lokasi baru. */
    fun restore(item: TrashItem): File {
        val parent = File(item.originalPath).parentFile ?: FileOps.storageRoot()
        parent.mkdirs()
        val dest = if (File(parent, item.name).exists()) FileOps.uniqueFile(parent, item.name) else File(parent, item.name)
        move(item.file, dest)
        FileOps.delete(item.holder)
        write(read().filter { it.id != item.id })
        return dest
    }

    fun deletePermanent(item: TrashItem) {
        FileOps.delete(item.holder)
        write(read().filter { it.id != item.id })
    }

    /** Menghapus permanen item yang lebih dari [DAYS] hari. Mengembalikan jumlahnya. */
    fun purgeExpired(): Int {
        val cutoff = System.currentTimeMillis() - DAYS * 86_400_000L
        val old = read().filter { it.trashedAt < cutoff }
        for (i in old) deletePermanent(i)
        return old.size
    }
}
