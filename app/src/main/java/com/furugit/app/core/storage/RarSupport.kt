package com.furugit.app.core.storage

import com.furugit.app.core.common.L
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import java.io.File

/** Membaca arsip RAR (hanya baca: daftar isi dan ekstraksi) dengan junrar. */
object RarSupport {
    private fun norm(n: String) = n.replace('\\', '/')

    fun entries(f: File): List<ZipEntryInfo> = Archive(f).use { a ->
        a.fileHeaders.map { h ->
            val n = norm(h.fileName)
            ZipEntryInfo(if (h.isDirectory && !n.endsWith("/")) "$n/" else n, h.isDirectory, h.fullUnpackSize, h.mTime?.time ?: 0L)
        }
    }

    fun extract(f: File, paths: List<String>, destDir: File, policy: Conflict): Int {
        val all = entries(f)
        return Archive(f).use { a ->
            val byName = HashMap<String, FileHeader>()
            for (h in a.fileHeaders) byName[norm(h.fileName)] = h
            FileOps.extractGeneric(all, paths, destDir, policy) { name, out ->
                val h = byName[name]
                if (h != null) a.extractFile(h, out)
            }
        }
    }

    fun extractAll(f: File, dest: File): Int {
        val tops = entries(f).map { e -> e.name.substringBefore('/') + (if (e.name.contains('/')) "/" else "") }.distinct()
        return extract(f, tops, dest, Conflict.OVERWRITE)
    }
}
