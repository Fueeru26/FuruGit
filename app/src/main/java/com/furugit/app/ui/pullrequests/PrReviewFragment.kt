package com.furugit.app.ui.pullrequests

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.pullrequests.PrFile
import com.furugit.app.github.pullrequests.PrReview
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
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.components.space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Review PR: file yang berubah beserta diff-nya, review sebelumnya, lalu Approve, Request changes, atau komentar. */
class PrReviewFragment : BaseFragment() {
    companion object {
        fun of(number: Int, title: String): PrReviewFragment {
            val f = PrReviewFragment()
            val b = Bundle()
            b.putInt("number", number)
            b.putString("title", title)
            f.arguments = b
            return f
        }
    }

    override val affectsRepo: Boolean get() = false
    private var gh: GhRepo? = null
    private val number get() = arguments?.getInt("number") ?: 0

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
        content.label("#" + number + " " + (arguments?.getString("title") ?: ""), 16f, bold = true)
        content.space(8)
        content.hrow {
            button("Approve") { submit("APPROVE") }
            button(tr("Minta perubahan", "Request changes"), true) { submit("REQUEST_CHANGES") }
        }
        content.button(tr("Komentar saja", "Comment only"), true) { submit("COMMENT") }
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        content.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        box.hint(tr("Memuat file dan review…", "Loading files and reviews…"))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val g = GhRest.repoFor(GitRemote.remoteUrl(r.path), tr("Review PR", "PR review"), "Pull requests")
                gh = g
                val files = PullRequestsApi.files(g, number)
                val reviews = PullRequestsApi.reviews(g, number)
                if (view == null) return@launch
                render(box, files, reviews)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    box.removeAllViews()
                    box.hint(e.friendly())
                    box.button(tr("Coba lagi", "Retry")) { refresh() }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun render(box: LinearLayout, files: List<PrFile>, reviews: List<PrReview>) {
        box.removeAllViews()
        if (reviews.isNotEmpty()) {
            box.card {
                sectionLabel(tr("Review sebelumnya", "Earlier reviews"))
                for (v in reviews.takeLast(8)) {
                    label(v.author + " · " + stateLabel(v.state), 14f, bold = true)
                    if (v.body.isNotBlank()) hint(v.body.take(300))
                }
            }
        }
        box.card {
            label(files.size.toString() + tr(" file berubah · ", " files changed · ") + "+" + files.sumOf { it.additions } + " −" + files.sumOf { it.deletions }, 15f, bold = true)
            if (files.size >= 100) hint(tr("Menampilkan 100 file pertama.", "Showing the first 100 files."))
        }
        for (f in files) {
            box.rowCard(
                R.drawable.ic_text, f.name, statusLabel(f.status) + " · +" + f.additions + " −" + f.deletions,
                onClick = {
                    if (f.patch.isBlank()) Dialogs.info(ctx, f.name, tr("Tidak ada diff teks (file biner atau diff terlalu besar). Buka di GitHub.", "No text diff (binary file or the diff is too large). Open it on GitHub."))
                    else Dialogs.text(ctx, f.name, colorizeDiff(f.patch))
                }
            )
        }
    }

    private fun statusLabel(s: String): String = when (s) {
        "added" -> tr("Baru", "Added")
        "removed" -> tr("Dihapus", "Removed")
        "renamed" -> tr("Diganti nama", "Renamed")
        else -> tr("Diubah", "Modified")
    }

    private fun stateLabel(s: String): String = when (s) {
        "APPROVED" -> "Approve"
        "CHANGES_REQUESTED" -> tr("Minta perubahan", "Changes requested")
        "COMMENTED" -> tr("Komentar", "Commented")
        "DISMISSED" -> tr("Dibatalkan", "Dismissed")
        else -> s
    }

    private fun submit(event: String) {
        val g = gh
        if (g == null) {
            Dialogs.toast(ctx, tr("Tunggu sampai data termuat.", "Wait until the data has loaded."))
            return
        }
        var et: EditText? = null
        val title = when (event) {
            "APPROVE" -> "Approve"
            "REQUEST_CHANGES" -> tr("Minta perubahan", "Request changes")
            else -> tr("Komentar review", "Review comment")
        }
        Dialogs.form(ctx, title + " #" + number, tr("Kirim", "Send"), { box ->
            et = box.input(if (event == "APPROVE") tr("Catatan (opsional)", "Note (optional)") else tr("Catatan review", "Review note"), "", true)
        }) {
            val body = et?.text?.toString()?.trim().orEmpty()
            if (event != "APPROVE" && body.isEmpty()) {
                Dialogs.toast(ctx, tr("Catatan wajib diisi", "A note is required"))
            } else {
                work({ PullRequestsApi.submitReview(g, number, event, body) }) {
                    Dialogs.toast(ctx, tr("Review terkirim", "Review sent"))
                    refresh()
                }
            }
        }
    }
}
