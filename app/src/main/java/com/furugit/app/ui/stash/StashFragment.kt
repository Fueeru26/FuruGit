package com.furugit.app.ui.stash

import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.tr
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.stash.GitStash
import com.furugit.app.git.stash.StashInfo
import com.furugit.app.git.status.ChangeKind
import com.furugit.app.git.status.GitStatus
import com.furugit.app.git.status.StatusInfo
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.components.space
import com.furugit.app.ui.components.title

/** Halaman Stash: ringkasan, simpan perubahan sementara (biasa atau cepat), lalu apply / pop / drop. */
class StashFragment : BaseFragment() {
    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(10)
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        gitQuiet("Stash", {
            GitRepository.use(r.path) { g -> Pair(GitStash.stashList(g), GitStatus.status(g)) }
        }) { (stashes, st) -> render(r, body, stashes, st) }
    }

    private fun render(r: RepoEntry, body: LinearLayout, stashes: List<StashInfo>, st: StatusInfo) {
        body.removeAllViews()
        val tracked = st.staged.size + st.unstaged.count { it.kind != ChangeKind.UNTRACKED }
        val untracked = st.unstaged.count { it.kind == ChangeKind.UNTRACKED }

        body.card {
            sectionLabel(tr("Ringkasan", "Summary"))
            label("Branch: " + st.branch, 15f, bold = true)
            label(
                if (tracked == 0 && untracked == 0) tr("Tidak ada perubahan untuk di-stash.", "No changes to stash.")
                else tr("Siap di-stash: ", "Ready to stash: ") + tracked + tr(" file berubah", " changed files") +
                    (if (untracked > 0) " · " + untracked + tr(" file baru", " new files") else ""),
                14f
            )
            label(tr("Stash tersimpan: ", "Saved stashes: ") + stashes.size, 14f, dim = true)
        }

        body.hrow {
            button(tr("Stash perubahan", "Stash changes")) { stashDialog(r) }
            button(tr("Stash cepat", "Quick stash"), true) { quickStash(r, tracked + untracked) }
        }
        body.hrow {
            val pop = button(tr("Pop terbaru", "Pop latest"), true) {
                if (stashes.isEmpty()) {
                    Dialogs.toast(ctx, tr("Tidak ada stash", "No stashes"))
                } else {
                    sure(tr("Pop stash terbaru?", "Pop the latest stash?"), stashes[0].message, "Pop") {
                        git("Pop stash", { GitRepository.use(r.path) { g -> GitStash.stashPop(g, stashes[0].index) } }) { refresh() }
                    }
                }
            }
            if (stashes.isEmpty()) pop.setDimmed(true)
            button(tr("Hapus semua", "Delete all"), true) {
                if (stashes.isEmpty()) Dialogs.toast(ctx, tr("Tidak ada stash", "No stashes"))
                else Dialogs.confirm(ctx, tr("Hapus semua stash?", "Delete all stashes?"), tr("Tidak bisa dikembalikan.", "This cannot be undone."), tr("Hapus", "Delete")) {
                    git("Hapus semua stash", { GitRepository.use(r.path) { GitStash.stashClear(it) } }) { refresh() }
                }
            }
        }

        body.title(tr("Daftar stash", "Stash list"))
        if (stashes.isEmpty()) {
            body.card {
                label(tr("Belum ada stash.", "No stashes yet."), 15f, bold = true)
                hint(tr("Stash menyimpan perubahan yang belum di-commit ke tempat aman, sehingga folder kembali bersih dan kamu bisa pindah branch.", "A stash keeps your uncommitted changes safe so the folder is clean again and you can switch branches."))
            }
        }
        for (s in stashes) {
            body.rowCard(
                R.drawable.ic_stash, "stash@{" + s.index + "}  " + s.message, fmtTime(s.time),
                onClick = { stashActions(r, s) }
            )
        }

        body.card {
            sectionLabel(tr("Tips", "Tips"))
            hint(tr("• Apply menerapkan stash tanpa menghapusnya; Pop menerapkan lalu menghapus.", "• Apply restores a stash and keeps it; Pop restores and removes it."))
            hint(tr("• Centang \"file baru\" bila file yang belum di-track ingin ikut disimpan.", "• Tick \"new files\" to also stash untracked files."))
            hint(tr("• Stash cepat memberi pesan otomatis dan ikut menyimpan file baru.", "• Quick stash uses an automatic message and includes new files."))
            hint(tr("• Titik merah di menu Stash berarti ada stash yang masih tersimpan.", "• The red dot on the Stash menu means a stash is still saved."))
        }
    }

    private fun quickStash(r: RepoEntry, changes: Int) {
        if (changes == 0) {
            Dialogs.toast(ctx, tr("Tidak ada perubahan untuk di-stash", "No changes to stash"))
            return
        }
        val msg = "Stash " + fmtTime(System.currentTimeMillis())
        git("Stash cepat", { GitRepository.use(r.path) { GitStash.stashSave(it, msg, true) } }) { refresh() }
    }

    private fun stashDialog(r: RepoEntry) {
        var etMsg: EditText? = null
        var cb: CheckBox? = null
        Dialogs.form(ctx, "Stash perubahan", "Stash", { box ->
            etMsg = box.input("Pesan (opsional)")
            val c = CheckBox(ctx)
            c.text = tr("Sertakan file baru (untracked)", "Include new files (untracked)")
            box.addView(c)
            cb = c
        }) {
            val m = etMsg?.text?.toString()?.trim() ?: ""
            val inc = cb?.isChecked ?: false
            git("Stash", { GitRepository.use(r.path) { GitStash.stashSave(it, m, inc) } }) { refresh() }
        }
    }

    private fun stashActions(r: RepoEntry, s: StashInfo) {
        Dialogs.choose(ctx, "stash@{" + s.index + "}", listOf("Apply (stash tetap ada)", "Pop (apply lalu hapus)", "Drop (hapus)")) {
            when (it) {
                0 -> sure("Apply stash?", "Perubahan dari stash diterapkan; stash tetap ada.", "Apply") {
                    git("Apply stash", { GitRepository.use(r.path) { g -> GitStash.stashApply(g, s.index) } }) { refresh() }
                }
                1 -> sure("Pop stash?", "Perubahan dari stash diterapkan lalu stash dihapus.", "Pop") {
                    git("Pop stash", { GitRepository.use(r.path) { g -> GitStash.stashPop(g, s.index) } }) { refresh() }
                }
                else -> Dialogs.confirm(ctx, "Drop stash?", s.message, "Drop") {
                    git("Drop stash", { GitRepository.use(r.path) { g -> GitStash.stashDrop(g, s.index) } }) { refresh() }
                }
            }
        }
    }
}
