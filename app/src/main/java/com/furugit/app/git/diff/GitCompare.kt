package com.furugit.app.git.diff

import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.L
import com.furugit.app.git.history.CommitInfo
import java.io.ByteArrayOutputStream
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.revwalk.filter.RevFilter
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import org.eclipse.jgit.treewalk.filter.PathFilter
import org.eclipse.jgit.util.io.DisabledOutputStream

/** Satu file yang berbeda; [change] adalah ADD, MODIFY, DELETE, RENAME, atau COPY. */
class DiffFile(val path: String, val oldPath: String, val change: String, val added: Int, val removed: Int)

class CompareResult(val files: List<DiffFile>, val commits: List<CommitInfo>)

/**
 * Membandingkan dua ref (branch, tag, atau commit): perubahan di [head] sejak bercabang dari [base]
 * (sama seperti halaman Compare / PR di GitHub).
 */
object GitCompare {
    private fun idOf(g: Git, ref: String): ObjectId = g.repository.resolve(ref) ?: throw GitUserError("Ref tidak ditemukan: $ref")

    private fun baseId(g: Git, a: ObjectId, b: ObjectId): ObjectId {
        RevWalk(g.repository).use { m ->
            m.revFilter = RevFilter.MERGE_BASE
            m.markStart(m.parseCommit(a))
            m.markStart(m.parseCommit(b))
            return m.next()?.id ?: a
        }
    }

    fun compare(g: Git, base: String, head: String): CompareResult {
        val repo = g.repository
        val a = idOf(g, base)
        val b = idOf(g, head)
        val mb = baseId(g, a, b)
        val files = ArrayList<DiffFile>()
        RevWalk(repo).use { w ->
            val oldTree = w.parseCommit(mb).tree.id
            val newTree = w.parseCommit(b).tree.id
            repo.newObjectReader().use { reader ->
                val o = CanonicalTreeParser()
                o.reset(reader, oldTree)
                val n = CanonicalTreeParser()
                n.reset(reader, newTree)
                DiffFormatter(DisabledOutputStream.INSTANCE).use { df ->
                    df.setRepository(repo)
                    df.isDetectRenames = true
                    for (e in df.scan(o, n)) {
                        var add = 0
                        var del = 0
                        for (ed in df.toFileHeader(e).toEditList()) {
                            del += ed.endA - ed.beginA
                            add += ed.endB - ed.beginB
                        }
                        val path = if (e.changeType.name == "DELETE") e.oldPath else e.newPath
                        files.add(DiffFile(path, e.oldPath, e.changeType.name, add, del))
                    }
                }
            }
        }
        val commits = g.log().addRange(a, b).call().map {
            CommitInfo(it.name, it.name.substring(0, 7), it.shortMessage, it.authorIdent.name, it.commitTime * 1000L)
        }
        return CompareResult(files, commits)
    }

    /** Diff unified untuk satu file. */
    fun fileDiff(g: Git, base: String, head: String, path: String): String {
        val repo = g.repository
        val a = idOf(g, base)
        val b = idOf(g, head)
        val mb = baseId(g, a, b)
        val out = ByteArrayOutputStream()
        RevWalk(repo).use { w ->
            val oldTree = w.parseCommit(mb).tree.id
            val newTree = w.parseCommit(b).tree.id
            repo.newObjectReader().use { reader ->
                val o = CanonicalTreeParser()
                o.reset(reader, oldTree)
                val n = CanonicalTreeParser()
                n.reset(reader, newTree)
                DiffFormatter(out).use { df ->
                    df.setRepository(repo)
                    df.pathFilter = PathFilter.create(path)
                    df.format(o, n)
                }
            }
        }
        val text = out.toString("UTF-8")
        return if (text.length > 300_000) text.take(300_000) + "\n… (dipotong)" else text.ifBlank { "(tidak ada perbedaan teks)" }
    }
}
