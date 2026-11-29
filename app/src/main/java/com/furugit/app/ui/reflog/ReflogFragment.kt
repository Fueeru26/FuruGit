package com.furugit.app.ui.reflog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.LinearLayout
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.tr
import com.furugit.app.git.branch.GitBranch
import com.furugit.app.git.history.GitHistory
import com.furugit.app.git.reflog.GitReflog
import com.furugit.app.git.reflog.ReflogInfo
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import org.eclipse.jgit.api.ResetCommand

/**
 * Reflog & Pemulihan: riwayat posisi HEAD (atau branch) untuk menemukan commit yang "hilang" setelah Reset, Undo, Amend,
 * atau branch yang terhapus, lalu membuat branch baru dari sana atau mereset ke sana.
 */
class ReflogFragment : BaseFragment() {
    private val pageSize = 50
    private var ref = "HEAD"
    private var page = 0

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.hint(
            tr(
                "Setiap perpindahan HEAD (commit, reset, checkout, merge) dicatat di sini. Commit yang \"hilang\" biasanya masih bisa dipulihkan.",
                "Every move of HEAD (commit, reset, checkout, merge) is recorded here. A \"lost\" commit can usually still be recovered."
            )
        )
        content.button(tr("Lihat: ", "Show: ") + ref, true) { pickRef(r) }
        val box = content.card { }
        gitQuiet("Reflog", { GitRepository.use(r.path) { GitReflog.list(it, ref) } }) { list -> render(r, box, list) }
    }

    private fun pickRef(r: RepoEntry) {
        gitQuiet("Daftar branch", { GitRepository.use(r.path) { GitBranch.branches(it) } }) { bs ->
            val names = listOf("HEAD") + bs.filter { !it.isRemote }.map { it.name }
            Dialogs.choose(ctx, tr("Reflog dari", "Reflog of"), names) {
                ref = if (it == 0) "HEAD" else "refs/heads/" + names[it]
                page = 0
                refresh()
            }
        }
    }

    private fun render(r: RepoEntry, box: LinearLayout, list: List<ReflogInfo>) {
        box.removeAllViews()
        if (list.isEmpty()) {
            box.hint(tr("Reflog kosong.", "The reflog is empty."))
            return
        }
        val pages = maxOf(1, (list.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(list.size, from + pageSize)
        box.hint(list.size.toString() + tr(" catatan (terbaru di atas)", " entries (newest first)"))
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            render(r, box, list)
        }
        for (e in list.subList(from, to)) {
            box.rowCard(
                R.drawable.ic_restore, e.message.ifBlank { e.comment },
                "HEAD@{" + e.index + "} · " + e.shortId + " · " + fmtTime(e.time) + "\n" + e.comment,
                onClick = { actions(r, e) }
            )
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            render(r, box, list)
        }
    }

    private fun actions(r: RepoEntry, e: ReflogInfo) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        add(tr("Detail", "Details")) {
            Dialogs.info(ctx, e.shortId, e.message + "\n\n" + e.comment + "\n\n" + tr("Commit: ", "Commit: ") + e.id + "\n" + tr("Sebelumnya: ", "Previous: ") + e.oldId + "\n" + fmtTime(e.time))
        }
        add(tr("Buat branch dari sini (pulihkan)", "Create a branch from here (recover)")) { branchFrom(r, e) }
        add(tr("Reset branch aktif ke sini…", "Reset the current branch to here…")) { resetTo(r, e) }
        add("Cherry-pick") {
            sure("Cherry-pick?", e.shortId + "  " + e.message, "Cherry-pick") {
                git("Cherry-pick ${e.shortId}", { GitRepository.use(r.path) { GitHistory.cherryPick(it, e.id) } }) { refresh() }
            }
        }
        add(tr("Salin hash", "Copy hash")) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("hash", e.id))
            Dialogs.toast(ctx, tr("Hash disalin.", "Hash copied."))
        }
        Dialogs.choose(ctx, e.shortId + "  " + e.message, acts.map { it.first }) { acts[it].second() }
    }

    private fun branchFrom(r: RepoEntry, e: ReflogInfo) {
        Dialogs.prompt(ctx, tr("Branch baru dari ", "New branch from ") + e.shortId, tr("Nama branch, mis. pulih-" + e.shortId, "Branch name, e.g. recover-" + e.shortId), "pulih-" + e.shortId) { name ->
            if (name.isNotEmpty()) git("Buat branch $name", { GitRepository.use(r.path) { GitReflog.branchFrom(it, name, e.id) } }) { refresh() }
        }
    }

    private fun resetTo(r: RepoEntry, e: ReflogInfo) {
        val modes = listOf(
            tr("Soft: perubahan tetap di-stage", "Soft: keep changes staged"),
            tr("Mixed: perubahan jadi belum di-stage", "Mixed: make changes unstaged"),
            tr("HARD: buang semua perubahan", "HARD: discard all changes")
        )
        Dialogs.choose(ctx, tr("Reset ke ", "Reset to ") + e.shortId, modes) { i ->
            val mode = listOf(ResetCommand.ResetType.SOFT, ResetCommand.ResetType.MIXED, ResetCommand.ResetType.HARD)[i]
            val warn = if (i == 2) tr("Perubahan yang belum di-commit akan hilang permanen.", "Uncommitted changes will be lost for good.") else tr("Bisa dibatalkan lewat Reflog.", "Can be undone through the Reflog.")
            Dialogs.confirm(ctx, tr("Reset branch aktif?", "Reset the current branch?"), e.shortId + "  " + e.message + "\n\n" + warn, "Reset") {
                git("Reset ${e.shortId}", { GitRepository.use(r.path) { GitHistory.reset(it, e.id, mode) } }) { refresh() }
            }
        }
    }
}
