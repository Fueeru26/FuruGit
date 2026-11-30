package com.furugit.app.ui.issues

import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.issues.Issue
import com.furugit.app.github.issues.IssuesApi
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.ItemMeta
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.dropdown
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.openLink
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Masalah (Issues): daftar, buat, komentar, tutup / buka kembali issue di GitHub. */
class IssuesFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private val states = listOf("open", "closed", "all")
    private var state = "open"
    private var page = 1
    private val feature get() = tr("Masalah", "Issues")

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.button(tr("Masalah baru", "New issue")) { newIssue(r) }
        val names = listOf(tr("Status: Terbuka", "Status: Open"), tr("Status: Ditutup", "Status: Closed"), tr("Status: Semua", "Status: All"))
        content.dropdown(names, states.indexOf(state)) { i ->
            state = states[i]
            refresh()
        }
        val list = LinearLayout(ctx)
        list.orientation = LinearLayout.VERTICAL
        list.clipChildren = false
        content.addView(list, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        val foot = LinearLayout(ctx)
        foot.orientation = LinearLayout.VERTICAL
        content.addView(foot, LinearLayout.LayoutParams(MATCH, WRAP))
        page = 1
        load(r, list, foot)
    }

    private fun load(r: RepoEntry, list: LinearLayout, foot: LinearLayout) {
        val act = requireActivity() as MainActivity
        foot.removeAllViews()
        foot.hint(tr("Memuat daftar masalah…", "Loading issues…"))
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Issues")
                val res = IssuesApi.list(gh, state, page)
                if (view == null) return@launch
                foot.removeAllViews()
                if (res.items.isEmpty() && page == 1) foot.hint(tr("Tidak ada masalah untuk filter ini.", "No issues for this filter."))
                for (issue in res.items) addCard(gh, list, issue)
                if (res.more) {
                    foot.button(tr("Muat lebih banyak", "Load more"), true) {
                        page++
                        load(r, list, foot)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    foot.removeAllViews()
                    foot.hint(e.friendly())
                    foot.button(tr("Coba lagi", "Retry")) { refresh() }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun statusOf(i: Issue): String = if (i.isOpen) tr("Terbuka", "Open") else tr("Ditutup", "Closed")

    private fun addCard(gh: GhRepo, list: LinearLayout, i: Issue) {
        val labels = if (i.labels.isEmpty()) "" else " · " + i.labels.joinToString(", ")
        list.rowCard(
            R.drawable.ic_issue, "#" + i.number + " " + i.title,
            statusOf(i) + " · " + i.author + " · " + fmtTime(i.time) + " · " + i.comments + " " + tr("komentar", "comments") + labels,
            onClick = { actions(gh, i) }
        )
    }

    private fun actions(gh: GhRepo, i: Issue) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        add(tr("Lihat detail", "View details")) { detail(gh, i) }
        add(tr("Komentar", "Comment")) { comment(gh, i) }
        add("Label…") { meta(gh).labels(i.number, i.labels) }
        add("Assignee…") { meta(gh).assignees(i.number, i.assignees) }
        add("Milestone…") { meta(gh).milestone(i.number) }
        if (i.isOpen) add(tr("Tutup masalah", "Close issue")) { setState(gh, i, false) }
        else add(tr("Buka kembali", "Reopen")) { setState(gh, i, true) }
        add(tr("Buka di GitHub", "Open on GitHub")) { ctx.openLink(i.url) }
        Dialogs.choose(ctx, "#" + i.number, acts.map { it.first }) { acts[it].second() }
    }

    private fun meta(g: GhRepo) = ItemMeta(ctx, g, { block, done -> work(block) { done() } }) { refresh() }

    /** Pelaksana untuk ItemMeta (memuat daftar dan mengubah label, assignee, milestone); error tampil sebagai toast, lalu memanggil [onDone]. */
    private fun work(block: suspend () -> Unit, onDone: () -> Unit) {
        gitQuiet(tr("Perbarui item", "Update item"), block) { onDone() }
    }

    private fun detail(gh: GhRepo, i: Issue) {
        gitQuiet("Issue #" + i.number, { IssuesApi.comments(gh, i.number) }) { comments ->
            val sb = StringBuilder()
            sb.append(statusOf(i)).append(" · ").append(tr("Oleh ", "By ")).append(i.author).append(" · ").append(fmtTime(i.time)).append("\n")
            if (i.labels.isNotEmpty()) sb.append("Label: ").append(i.labels.joinToString(", ")).append("\n")
            if (i.assignees.isNotEmpty()) sb.append("Assignee: ").append(i.assignees.joinToString(", ")).append("\n")
            if (i.milestone.isNotEmpty()) sb.append("Milestone: ").append(i.milestone).append("\n")
            sb.append("\n").append(i.body.ifBlank { tr("(tanpa deskripsi)", "(no description)") }.take(1500))
            if (comments.isNotEmpty()) {
                sb.append("\n\n— ").append(tr("Komentar", "Comments")).append(" —")
                for (c in comments.takeLast(10)) sb.append("\n\n").append(c.author).append(": ").append(c.body.take(400))
            }
            Dialogs.info(ctx, "#" + i.number + " " + i.title, sb.toString())
        }
    }

    private fun setState(gh: GhRepo, i: Issue, open: Boolean) {
        val title = if (open) tr("Buka kembali masalah?", "Reopen issue?") else tr("Tutup masalah?", "Close issue?")
        sure(title, "#" + i.number + " " + i.title, if (open) tr("Buka", "Reopen") else tr("Tutup", "Close")) {
            git(title.removeSuffix("?") + " #" + i.number, { IssuesApi.setState(gh, i.number, open) }) { refresh() }
        }
    }

    private fun comment(gh: GhRepo, i: Issue) {
        var et: EditText? = null
        Dialogs.form(ctx, tr("Komentar", "Comment") + " #" + i.number, tr("Kirim", "Send"), { box ->
            et = box.input(tr("Tulis komentar", "Write a comment"), "", true)
        }) {
            val text = et?.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) git("Komentar issue #" + i.number, { IssuesApi.addComment(gh, i.number, text) })
        }
    }

    private fun newIssue(r: RepoEntry) {
        var etTitle: EditText? = null
        var etBody: EditText? = null
        Dialogs.form(ctx, tr("Masalah baru", "New issue"), tr("Buat", "Create"), { box ->
            etTitle = box.input(tr("Judul", "Title"))
            etBody = box.input(tr("Deskripsi (opsional)", "Description (optional)"), "", true)
        }) {
            val t = etTitle?.text?.toString()?.trim().orEmpty()
            if (t.isEmpty()) {
                Dialogs.toast(ctx, tr("Judul wajib diisi", "Title is required"))
            } else {
                val body = etBody?.text?.toString()?.trim().orEmpty()
                git("Buat masalah", {
                    val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Issues")
                    IssuesApi.create(gh, t, body)
                }) { refresh() }
            }
        }
    }
}
