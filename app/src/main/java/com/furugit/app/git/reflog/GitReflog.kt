package com.furugit.app.git.reflog

import kotlin.math.max
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.revwalk.RevWalk

class ReflogInfo(val index: Int, val id: String, val oldId: String, val message: String, val comment: String, val time: Long) {
    val shortId: String get() = id.take(7)
}

/** Reflog: riwayat posisi HEAD atau branch, untuk memulihkan commit yang "hilang". */
object GitReflog {
    /** [ref] mis. "HEAD" atau "refs/heads/main"; entri terbaru lebih dulu. */
    fun list(g: Git, ref: String, max: Int = 200): List<ReflogInfo> {
        val entries = g.reflog().setRef(ref).call().toList().take(max)
        RevWalk(g.repository).use { w ->
            return entries.mapIndexed { i, e ->
                val msg = try {
                    w.parseCommit(e.newId).shortMessage
                } catch (x: Exception) {
                    ""
                }
                ReflogInfo(i, e.newId.name, e.oldId.name, msg, e.comment ?: "", e.who.getWhen().time)
            }
        }
    }

    /** Membuat branch [name] yang menunjuk ke commit [id] tanpa berpindah. */
    fun branchFrom(g: Git, name: String, id: String) {
        g.branchCreate().setName(name).setStartPoint(id).call()
    }
}
