package com.furugit.app.ui.compare

import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.branch.GitBranch
import com.furugit.app.git.diff.CompareResult
import com.furugit.app.git.diff.DiffFile
import com.furugit.app.git.diff.GitCompare
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.pullrequests.PullRequestsApi
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.colorizeDiff
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Bandingkan: diff antara dua branch, tag, atau commit (perubahan di sisi "Bandingkan" sejak bercabang dari "Base"),
 * lengkap dengan daftar commit dan diff tiap file, lalu langsung buat PR dari hasilnya.
 */
class CompareFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private var base = ""
    private var head = ""
    private var current = ""
    private var branches: List<String> = emptyList()

    private fun <T> work(block: suspend () -> T, onDone: (T) -> Unit) {
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val r = block()
                if (view != null) onDone(r)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) Dialogs.result(ctx, false, e.friendly())
            } finally {
                act.setBusy(false)
            }
        }
    }

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        gitQuiet("Branch", { GitRepository.use(r.path) { GitBranch.branches(it) } }) { bs ->
            val locals = bs.filter { !it.isRemote }.map { it.name }
            branches = locals + bs.filter { it.isRemote }.map { it.name }
            current = bs.firstOrNull { it.isCurrent && !it.isRemote }?.name ?: ""
            if (head.isEmpty()) head = current.ifEmpty { "HEAD" }
            if (base.isEmpty()) base = listOf("main", "master").firstOrNull { it in locals && it != head } ?: locals.firstOrNull { it != head } ?: "HEAD"
            build(r)
        }
    }

    private fun build(r: RepoEntry) {
        content.removeAllViews()
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.hint(
            tr(
                "Menampilkan perubahan di \"Bandingkan\" sejak bercabang dari \"Base\" (seperti halaman Compare di GitHub).",
                "Shows the changes on \"Compare\" since it branched from \"Base\" (like GitHub's Compare page)."
            )
        )
        content.hrow {
            button("Base: $base", true) { pickRef(true, r) }
            button(tr("Bandingkan: ", "Compare: ") + head, true) { pickRef(false, r) }
        }
        content.hrow {
            button(tr("Tukar", "Swap"), true) {
                val t = base
                base = head
                head = t
                build(r)
            }
            button(tr("Buat PR dari hasil ini", "Create a PR from this")) { createPr(r) }
        }
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        content.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        if (base == head) {
            box.hint(tr("Base dan Bandingkan sama; pilih dua ref yang berbeda.", "Base and Compare are the same; pick two different refs."))
            return
        }
        val b = base
        val h = head
        gitQuiet("Bandingkan", { GitRepository.use(r.path) { GitCompare.compare(it, b, h) } }) { res -> render(r, box, res) }
    }

    private fun render(r: RepoEntry, box: LinearLayout, res: CompareResult) {
        box.removeAllViews()
        val add = res.files.sumOf { it.added }
        val del = res.files.sumOf { it.removed }
        box.card {
            label(res.files.size.toString() + tr(" file berubah · ", " files changed · ") + "+$add −$del", 15f, bold = true)
            label(res.commits.size.toString() + tr(" commit di Bandingkan yang belum ada di Base", " commits on Compare that Base does not have"), 13f, dim = true)
        }
        if (res.commits.isNotEmpty()) {
            box.button(tr("Daftar commit", "Commit list") + " (" + res.commits.size + ")", true) {
                Dialogs.choose(ctx, tr("Commit", "Commits"), res.commits.map { it.shortId + "  " + it.message }) { i ->
                    val c = res.commits[i]
                    Dialogs.info(ctx, c.shortId, c.message + "\n\n" + c.author + " · " + fmtTime(c.time) + "\n" + c.id)
                }
            }
        }
        if (res.files.isEmpty()) box.hint(tr("Tidak ada perbedaan.", "No differences."))
        for (f in res.files) {
            box.rowCard(
                R.drawable.ic_text, f.path,
                changeLabel(f.change) + " · +" + f.added + " −" + f.removed,
                onClick = { showDiff(r, f) }
            )
        }
    }

    private fun changeLabel(c: String): String = when (c) {
        "ADD" -> tr("Baru", "Added")
        "DELETE" -> tr("Dihapus", "Deleted")
        "RENAME" -> tr("Diganti nama", "Renamed")
        "COPY" -> tr("Disalin", "Copied")
        else -> tr("Diubah", "Modified")
    }

    private fun showDiff(r: RepoEntry, f: DiffFile) {
        val b = base
        val h = head
        gitQuiet("Diff", { GitRepository.use(r.path) { GitCompare.fileDiff(it, b, h, f.path) } }) { text ->
            Dialogs.text(ctx, f.path, colorizeDiff(text))
        }
    }

    private fun pickRef(isBase: Boolean, r: RepoEntry) {
        val names = listOf("HEAD") + branches + listOf(tr("ID commit atau tag…", "Commit ID or tag…"))
        Dialogs.choose(ctx, if (isBase) "Base" else tr("Bandingkan", "Compare"), names) { i ->
            if (i == names.size - 1) {
                Dialogs.prompt(ctx, if (isBase) "Base" else tr("Bandingkan", "Compare"), tr("ID commit, tag, atau nama branch", "Commit ID, tag, or branch name")) { v ->
                    if (v.isNotEmpty()) {
                        if (isBase) base = v else head = v
                        build(r)
                    }
                }
            } else {
                if (isBase) base = names[i] else head = names[i]
                build(r)
            }
        }
    }

    private fun createPr(r: RepoEntry) {
        val headBranch = (if (head == "HEAD") current else head).removePrefix("origin/")
        if (headBranch.isEmpty() || (headBranch !in branches.map { it.removePrefix("origin/") }) || (base.removePrefix("origin/") !in branches.map { it.removePrefix("origin/") })) {
            Dialogs.info(ctx, tr("Buat PR", "Create a PR"), tr("PR dibuat dari dua nama branch. Pilih branch (bukan ID commit) untuk Base dan Bandingkan.", "A PR is made from two branch names. Pick branches (not commit IDs) for Base and Compare."))
            return
        }
        if (headBranch == base) {
            Dialogs.toast(ctx, tr("Base dan Bandingkan harus berbeda", "Base and Compare must differ"))
            return
        }
        val b = base.removePrefix("origin/")
        gitQuiet("Commit", { GitRepository.use(r.path) { GitCompare.compare(it, b, headBranch).commits } }) { commits ->
            var etTitle: EditText? = null
            var etBody: EditText? = null
            val defTitle = if (commits.size == 1) commits[0].message else headBranch
            val defBody = commits.joinToString("\n") { "- " + it.message }
            Dialogs.form(ctx, tr("Buat PR", "Create a PR"), tr("Buat", "Create"), { box ->
                box.hint("$headBranch → $b\n" + tr("Branch Bandingkan harus sudah di-push ke GitHub.", "The Compare branch must already be pushed to GitHub."))
                etTitle = box.input(tr("Judul", "Title"), defTitle)
                etBody = box.input(tr("Deskripsi (opsional)", "Description (optional)"), defBody, true)
            }) {
                val t = etTitle?.text?.toString()?.trim().orEmpty()
                if (t.isEmpty()) {
                    Dialogs.toast(ctx, tr("Judul wajib diisi", "Title is required"))
                } else {
                    val body = etBody?.text?.toString()?.trim().orEmpty()
                    work({
                        val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), tr("Bandingkan", "Compare"), "Pull requests")
                        PullRequestsApi.create(gh, t, body, headBranch, b)
                    }) { pr ->
                        Dialogs.result(ctx, true, "PR #" + pr.number + tr(" dibuat.", " created."))
                    }
                }
            }
        }
    }
}
