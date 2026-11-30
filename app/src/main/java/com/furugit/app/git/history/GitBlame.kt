package com.furugit.app.git.history

import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.L
import kotlin.math.max
import org.eclipse.jgit.api.Git

/** Satu baris dengan commit terakhir yang mengubahnya. */
class BlameLine(val index: Int, val text: String, val id: String, val author: String, val time: Long, val summary: String) {
    val shortId: String get() = id.take(7)
}

/** Blame: siapa terakhir mengubah tiap baris sebuah file, dan di commit mana (isi file seperti pada HEAD). */
object GitBlame {
    fun blame(g: Git, path: String, max: Int = 5000): List<BlameLine> {
        val head = g.repository.resolve("HEAD") ?: throw GitUserError("Belum ada commit.")
        val res = g.blame().setFilePath(path).setStartCommit(head).setFollowFileRenames(true).call()
            ?: throw GitUserError("File ini belum ada di riwayat commit (belum pernah di-commit).")
        res.computeAll()
        val text = res.resultContents
        val n = minOf(text.size(), max)
        return (0 until n).map { i ->
            val c = res.getSourceCommit(i)
            val a = res.getSourceAuthor(i)
            BlameLine(i, text.getString(i), c?.name ?: "", a?.name ?: "", (c?.commitTime ?: 0) * 1000L, c?.shortMessage ?: "")
        }
    }
}
