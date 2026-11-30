package com.furugit.app.ui.pullrequests

import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.branch.GitBranch
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.issues.IssuesApi
import com.furugit.app.github.pullrequests.PullRequest
import com.furugit.app.github.pullrequests.PullRequestsApi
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

/** Pengelola PR: daftar, buat, merge, tutup / buka kembali, dan komentar pull request di GitHub. */
class PullRequestsFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private val states = listOf("open", "closed", "all")
    private var state = "open"
    private var page = 1
    private val feature get() = tr("Pengelola PR", "PR Manager")

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.button(tr("PR baru", "New PR")) { newPr(r) }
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
        foot.hint(tr("Memuat pull request…", "Loading pull requests…"))
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Pull requests")
                val items = PullRequestsApi.list(gh, state, page)
                if (view == null) return@launch
                foot.removeAllViews()
                if (items.isEmpty() && page == 1) foot.hint(tr("Tidak ada pull request untuk filter ini.", "No pull requests for this filter."))
                for (pr in items) addCard(gh, list, pr)
                if (items.size >= 30) {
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

    private fun statusOf(pr: PullRequest): String = when {
        pr.merged -> tr("Di-merge", "Merged")
        pr.isOpen && pr.draft -> tr("Draf", "Draft")
        pr.isOpen -> tr("Terbuka", "Open")
        else -> tr("Ditutup", "Closed")
    }

    private fun addCard(gh: GhRepo, list: LinearLayout, pr: PullRequest) {
        list.rowCard(
            R.drawable.ic_pr, "#" + pr.number + " " + pr.title,
            statusOf(pr) + " · " + pr.head + " → " + pr.base + " · " + pr.author + " · " + fmtTime(pr.time),
            onClick = { actions(gh, pr) }
        )
    }

    private fun actions(gh: GhRepo, pr: PullRequest) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        add(tr("Lihat detail", "View details")) { detail(gh, pr) }
        add(tr("Review: file dan diff", "Review: files and diff")) {
            (requireActivity() as MainActivity).push(PrReviewFragment.of(pr.number, pr.title), "Review #" + pr.number)
        }
        add("Label…") { meta(gh).labels(pr.number, pr.labels) }
        add("Assignee…") { meta(gh).assignees(pr.number, pr.assignees) }
        add("Milestone…") { meta(gh).milestone(pr.number) }
        if (pr.isOpen) {
            add(tr("Merge…", "Merge…")) { mergeDialog(gh, pr) }
            add(tr("Tutup PR", "Close PR")) { setState(gh, pr, false) }
        } else if (!pr.merged) {
            add(tr("Buka kembali", "Reopen")) { setState(gh, pr, true) }
        }
        add(tr("Komentar", "Comment")) { comment(gh, pr) }
        add(tr("Buka di GitHub", "Open on GitHub")) { ctx.openLink(pr.url) }
        Dialogs.choose(ctx, "#" + pr.number, acts.map { it.first }) { acts[it].second() }
    }

    private fun meta(g: GhRepo) = ItemMeta(ctx, g, { block, done -> work(block) { done() } }) { refresh() }

    /** Pelaksana untuk ItemMeta (memuat daftar dan mengubah label, assignee, milestone); error tampil sebagai toast, lalu memanggil [onDone]. */
    private fun work(block: suspend () -> Unit, onDone: () -> Unit) {
        gitQuiet(tr("Perbarui item", "Update item"), block) { onDone() }
    }

    private fun detail(gh: GhRepo, pr: PullRequest) {
        gitQuiet("PR #" + pr.number, { IssuesApi.comments(gh, pr.number) }) { comments ->
            val sb = StringBuilder()
            sb.append(statusOf(pr)).append(" · ").append(pr.head).append(" → ").append(pr.base).append("\n")
            sb.append(tr("Oleh ", "By ")).append(pr.author).append(" · ").append(fmtTime(pr.time)).append("\n")
            if (pr.labels.isNotEmpty()) sb.append("Label: ").append(pr.labels.joinToString(", ")).append("\n")
            if (pr.assignees.isNotEmpty()) sb.append("Assignee: ").append(pr.assignees.joinToString(", ")).append("\n")
            if (pr.milestone.isNotEmpty()) sb.append("Milestone: ").append(pr.milestone).append("\n")
            sb.append("\n")
            sb.append(pr.body.ifBlank { tr("(tanpa deskripsi)", "(no description)") }.take(1500))
            if (comments.isNotEmpty()) {
                sb.append("\n\n— ").append(tr("Komentar", "Comments")).append(" —")
                for (c in comments.takeLast(10)) sb.append("\n\n").append(c.author).append(": ").append(c.body.take(400))
            }
            Dialogs.info(ctx, "#" + pr.number + " " + pr.title, sb.toString())
        }
    }

    private fun mergeDialog(gh: GhRepo, pr: PullRequest) {
        val methods = listOf("merge", "squash", "rebase")
        val names = listOf("Merge commit", "Squash and merge", "Rebase and merge")
        Dialogs.choose(ctx, "Merge #" + pr.number, names) { i ->
            sure(tr("Merge PR?", "Merge PR?"), "#" + pr.number + " " + pr.title + "\n" + pr.head + " → " + pr.base + "\n" + names[i], "Merge") {
                git("Merge PR #" + pr.number, { PullRequestsApi.merge(gh, pr.number, methods[i]) }) { refresh() }
            }
        }
    }

    private fun setState(gh: GhRepo, pr: PullRequest, open: Boolean) {
        val title = if (open) tr("Buka kembali PR?", "Reopen PR?") else tr("Tutup PR?", "Close PR?")
        sure(title, "#" + pr.number + " " + pr.title, if (open) tr("Buka", "Reopen") else tr("Tutup", "Close")) {
            git(title.removeSuffix("?") + " #" + pr.number, { PullRequestsApi.setState(gh, pr.number, open) }) { refresh() }
        }
    }

    private fun comment(gh: GhRepo, pr: PullRequest) {
        var et: EditText? = null
        Dialogs.form(ctx, tr("Komentar", "Comment") + " #" + pr.number, tr("Kirim", "Send"), { box ->
            et = box.input(tr("Tulis komentar", "Write a comment"), "", true)
        }) {
            val text = et?.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) git("Komentar PR #" + pr.number, { IssuesApi.addComment(gh, pr.number, text) })
        }
    }

    private fun newPr(r: RepoEntry) {
        gitQuiet("Daftar branch", { GitRepository.use(r.path) { GitBranch.branches(it) } }) { bs ->
            val locals = bs.filter { !it.isRemote }
            if (locals.size < 2) {
                Dialogs.info(
                    ctx, tr("PR baru", "New PR"),
                    tr(
                        "Butuh minimal dua branch lokal. Buat branch di menu Branch, push, lalu buat PR.",
                        "You need at least two local branches. Create one in the Branch menu, push it, then open the PR."
                    )
                )
                return@gitQuiet
            }
            val names = locals.map { it.name }
            var head = locals.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
            var base = listOf("main", "master").map { names.indexOf(it) }.firstOrNull { it >= 0 && it != head }
                ?: names.indices.first { it != head }
            var etTitle: EditText? = null
            var etBody: EditText? = null
            Dialogs.form(ctx, tr("PR baru", "New PR"), tr("Buat", "Create"), { box ->
                etTitle = box.input(tr("Judul", "Title"))
                etBody = box.input(tr("Deskripsi (opsional)", "Description (optional)"), "", true)
                box.label(tr("Dari branch (head)", "From branch (head)"), 13f, dim = true)
                box.dropdown(names, head) { head = it }
                box.label(tr("Ke branch (base)", "Into branch (base)"), 13f, dim = true)
                box.dropdown(names, base) { base = it }
                box.hint(tr("Branch asal harus sudah di-push ke GitHub.", "The head branch must already be pushed to GitHub."))
            }) {
                val t = etTitle?.text?.toString()?.trim().orEmpty()
                when {
                    t.isEmpty() -> Dialogs.toast(ctx, tr("Judul wajib diisi", "Title is required"))
                    head == base -> Dialogs.toast(ctx, tr("Branch asal dan tujuan harus berbeda", "Head and base branches must differ"))
                    else -> {
                        val body = etBody?.text?.toString()?.trim().orEmpty()
                        val h = names[head]
                        val b = names[base]
                        git("Buat PR", {
                            val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Pull requests")
                            PullRequestsApi.create(gh, t, body, h, b)
                        }) { refresh() }
                    }
                }
            }
        }
    }
}
