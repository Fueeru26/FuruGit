package com.furugit.app.ui.stash

import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.tx
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.stash.GitStash
import com.furugit.app.git.stash.StashInfo
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard

/** Halaman Stash: simpan perubahan sementara, lalu apply / pop / drop. */
class StashFragment : BaseFragment() {
    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        gitQuiet("Stash", { GitRepository.use(r.path) { GitStash.stashList(it) } }) { stashes -> render(r, body, stashes) }
    }

    private fun render(r: RepoEntry, body: LinearLayout, stashes: List<StashInfo>) {
        body.removeAllViews()
        body.hrow {
            button("Stash perubahan") { stashDialog(r) }
            button("Hapus semua", true) {
                if (stashes.isEmpty()) Dialogs.toast(ctx, "Tidak ada stash")
                else Dialogs.confirm(ctx, "Hapus semua stash?", "Tidak bisa dikembalikan.", "Hapus") {
                    git("Hapus semua stash", { GitRepository.use(r.path) { GitStash.stashClear(it) } }) { refresh() }
                }
            }
        }
        if (stashes.isEmpty()) body.hint("Tidak ada stash.")
        for (s in stashes) {
            body.rowCard(R.drawable.ic_stash, "stash@{" + s.index + "}  " + s.message, fmtTime(s.time),
                onClick = { stashActions(r, s) })
        }
    }

    private fun stashDialog(r: RepoEntry) {
        var etMsg: EditText? = null
        var cb: CheckBox? = null
        Dialogs.form(ctx, "Stash perubahan", "Stash", { box ->
            etMsg = box.input("Pesan (opsional)")
            val c = CheckBox(ctx)
            c.text = tx("Sertakan file baru (untracked)")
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
