package com.furugit.app.git.ignore

import com.furugit.app.core.common.tr
import java.io.File
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.dircache.DirCacheIterator
import org.eclipse.jgit.treewalk.FileTreeIterator
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.WorkingTreeIterator

/** Templat baris untuk .gitignore / .gitattributes. */
class IgnoreTemplate(val name: String, val lines: List<String>)

/** Membaca dan mengubah .gitignore / .gitattributes di working tree, serta melepas file ter-track yang ter-ignore. */
object GitIgnore {
    const val IGNORE = ".gitignore"
    const val ATTRIBUTES = ".gitattributes"

    fun read(repoPath: String, name: String): String? {
        val f = File(repoPath, name)
        return if (f.isFile) f.readText() else null
    }

    fun write(repoPath: String, name: String, text: String) {
        val t = if (text.isBlank()) "" else text.trimEnd() + "\n"
        File(repoPath, name).writeText(t)
    }

    /** Jumlah baris aturan (bukan kosong dan bukan komentar). */
    fun ruleCount(text: String): Int = text.lines().count { it.isNotBlank() && !it.trimStart().startsWith("#") }

    /** Menambahkan [lines] yang belum ada di file (file dibuat bila belum ada). Mengembalikan jumlah baris yang ditambahkan. */
    fun append(repoPath: String, name: String, lines: List<String>): Int {
        val old = read(repoPath, name).orEmpty()
        val have = old.lines().map { it.trim() }.toSet()
        val add = lines.map { it.trim() }.filter { it.isNotEmpty() && it !in have }
        if (add.isEmpty()) return 0
        val sb = StringBuilder(old.trimEnd())
        if (sb.isNotEmpty()) sb.append("\n")
        for (l in add) sb.append(l).append("\n")
        File(repoPath, name).writeText(sb.toString())
        return add.size
    }

    /** File yang sudah ter-track Git tetapi cocok dengan aturan ignore (ignore tidak berlaku bagi file ter-track). */
    fun trackedIgnored(g: Git): List<String> {
        val repo = g.repository
        val out = ArrayList<String>()
        TreeWalk(repo).use { walk ->
            walk.addTree(DirCacheIterator(repo.readDirCache()))
            walk.addTree(FileTreeIterator(repo))
            walk.isRecursive = true
            while (walk.next()) {
                val tracked = walk.getTree(0, DirCacheIterator::class.java)
                val work = walk.getTree(1, WorkingTreeIterator::class.java)
                if (tracked != null && work != null && work.isEntryIgnored()) out.add(walk.pathString)
            }
        }
        return out
    }

    /** Menghapus [paths] dari indeks Git (file tetap ada di disk). */
    fun untrack(g: Git, paths: List<String>) {
        val cmd = g.rm().setCached(true)
        for (p in paths) cmd.addFilepattern(p)
        cmd.call()
    }

    fun ignoreTemplates(): List<IgnoreTemplate> = listOf(
        IgnoreTemplate(
            "Android / Gradle",
            listOf(
                "# Gradle / Android", ".gradle/", "build/", "local.properties", "*.iml", ".idea/", "captures/",
                ".externalNativeBuild/", ".cxx/", "*.apk", "*.aab", "*.jks", "*.keystore", "keystore.properties", ".DS_Store"
            )
        ),
        IgnoreTemplate("Node.js", listOf("# Node.js", "node_modules/", "dist/", "npm-debug.log*", ".env", ".DS_Store")),
        IgnoreTemplate(
            "Python",
            listOf("# Python", "__pycache__/", "*.py[cod]", ".venv/", "venv/", ".env", "dist/", "build/", "*.egg-info/")
        )
    )

    fun attributeTemplates(): List<IgnoreTemplate> = listOf(
        IgnoreTemplate(tr("Normalisasi akhir baris", "Normalize line endings"), listOf("* text=auto")),
        IgnoreTemplate(
            tr("Berkas biner umum", "Common binary files"),
            listOf(
                "*.png binary", "*.jpg binary", "*.jpeg binary", "*.gif binary", "*.webp binary",
                "*.ttf binary", "*.otf binary", "*.zip binary", "*.apk binary", "*.jar binary"
            )
        ),
        IgnoreTemplate("Android / Gradle", listOf("*.bat text eol=crlf", "*.sh text eol=lf", "gradlew text eol=lf"))
    )
}
