package com.furugit.app.git.history

import com.furugit.app.core.common.GitUserError
import com.furugit.app.git.commit.GitCommit
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.status.GitStatus
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.revwalk.RevWalk

/** Mengubah commit terakhir: Amend, Undo, dan Squash. Semuanya menulis ulang riwayat lokal (Push biasa akan ditolak bila sudah di-push). */
object GitRewrite {
    /** Mengganti pesan commit terakhir dan memasukkan perubahan yang sudah di-stage ke dalamnya. */
    fun amend(g: Git, message: String) {
        if (!GitRepository.hasCommits(g)) throw GitUserError("Belum ada commit.")
        if (message.isBlank()) throw GitUserError("Pesan commit tidak boleh kosong.")
        g.commit().setAmend(true).setMessage(message).setCommitter(GitCommit.identity(g)).call()
    }

    /** Membatalkan commit terakhir; perubahannya tetap di-stage ([keepStaged]) atau jadi belum di-stage. Mengembalikan pesan commit itu. */
    fun undoLast(g: Git, keepStaged: Boolean): String {
        val head = g.repository.resolve("HEAD") ?: throw GitUserError("Belum ada commit.")
        RevWalk(g.repository).use { w ->
            val c = w.parseCommit(head)
            if (c.parentCount == 0) throw GitUserError("Ini commit pertama; tidak ada yang bisa di-undo.")
            if (c.parentCount > 1) throw GitUserError("Commit terakhir adalah merge; gunakan Reset di Riwayat Commit.")
            g.reset().setMode(if (keepStaged) ResetCommand.ResetType.SOFT else ResetCommand.ResetType.MIXED).setRef("HEAD~1").call()
            return c.shortMessage
        }
    }

    /** Pesan [n] commit terakhir (terbaru dulu), untuk pratinjau Squash. */
    fun recentMessages(g: Git, n: Int): List<String> {
        val head = g.repository.resolve("HEAD") ?: return emptyList()
        return g.log().add(head).setMaxCount(n).call().map { it.shortMessage }
    }

    /** Menggabungkan [n] commit terakhir menjadi satu commit baru dengan pesan [message]. */
    fun squash(g: Git, n: Int, message: String) {
        if (n < 2) throw GitUserError("Squash butuh minimal 2 commit.")
        if (message.isBlank()) throw GitUserError("Pesan commit tidak boleh kosong.")
        if (GitStatus.status(g).staged.isNotEmpty()) throw GitUserError("Ada perubahan yang sudah di-stage. Commit atau unstage dulu supaya tidak ikut tergabung.")
        val repo = g.repository
        val head = repo.resolve("HEAD") ?: throw GitUserError("Belum ada commit.")
        RevWalk(repo).use { w ->
            var c = w.parseCommit(head)
            for (i in 0 until n) {
                if (c.parentCount == 0) throw GitUserError("Riwayat hanya punya $i commit.")
                if (c.parentCount > 1) throw GitUserError("Ada commit merge di antara commit yang digabung.")
                c = w.parseCommit(c.getParent(0).id)
            }
            g.reset().setMode(ResetCommand.ResetType.SOFT).setRef(c.name).call()
        }
        val id = GitCommit.identity(g)
        g.commit().setMessage(message).setAuthor(id).setCommitter(id).call()
    }
}
