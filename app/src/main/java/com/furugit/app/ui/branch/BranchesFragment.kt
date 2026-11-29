package com.furugit.app.ui.branch

import android.widget.LinearLayout
import com.furugit.app.R
import com.furugit.app.git.branch.BranchInfo
import com.furugit.app.git.branch.GitBranch
import com.furugit.app.git.branch.GitMerge
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.status.GitStatus
import com.furugit.app.git.status.StatusInfo
import com.furugit.app.ui.components.Badge
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import com.furugit.app.ui.components.title

class BranchesFragment : BaseFragment() {
    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.button("Branch baru") { newBranch(r) }
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        gitQuiet("Branch", {
            GitRepository.use(r.path) { g -> Pair(GitBranch.branches(g), GitStatus.status(g)) }
        }) { (bs, st) -> render(r, body, bs, st) }
    }

    private fun render(r: RepoEntry, body: LinearLayout, bs: List<BranchInfo>, st: StatusInfo) {
        body.removeAllViews()
        body.label("Aktif: " + st.branch, 14f, dim = true)
        if (st.isMerging) body.hint("⚠ Ada merge yang belum selesai. Selesaikan di tab Perubahan.")

        body.title("Lokal")
        val local = bs.filter { !it.isRemote }
        if (local.isEmpty()) body.hint("Belum ada branch (buat commit pertama dulu).")
        for (b in local) {
            val tb = if (b.isCurrent) Badge(ctx, b.name, semibold = true) else null
            body.rowCard(R.drawable.ic_branch, b.name,
                if (b.isCurrent) "Branch aktif" else null, onClick = { branchActions(r, b, st) }, titleBadge = tb)
            if (tb != null) checkRemote(r.path, null, tb)
        }
        val remote = bs.filter { it.isRemote }
        if (remote.isNotEmpty()) {
            body.title("Remote")
            for (b in remote) {
                body.rowCard(R.drawable.ic_branch, b.name, null, onClick = { branchActions(r, b, st) })
            }
        }
    }

    private fun newBranch(r: RepoEntry) {
        Dialogs.prompt(ctx, "Branch baru (langsung pindah)", "Nama branch, mis. feature-translation") { name ->
            if (name.isNotEmpty()) {
                git("Buat branch $name", { GitRepository.use(r.path) { GitBranch.createBranch(it, name) } }) { refresh() }
            }
        }
    }

    private fun branchActions(r: RepoEntry, b: BranchInfo, st: StatusInfo) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        if (!b.isCurrent) {
            add(if (b.isRemote) "Checkout sebagai branch lokal" else "Pindah ke branch ini") {
                sure("Pindah branch?", "Working tree akan berpindah ke branch tersebut.\n\n${b.name}", "Pindah") {
                    git("Pindah ke ${b.name}", { GitRepository.use(r.path) { GitBranch.switchBranch(it, b.name, b.isRemote) } }) { refresh() }
                }
            }
            add("Merge ke ${st.branch}") {
                Dialogs.confirm(ctx, "Merge?", "Gabungkan ${b.name} ke ${st.branch}.", "Merge") {
                    git("Merge ${b.name}", { GitRepository.use(r.path) { GitMerge.merge(it, b.name) } }) { res ->
                        showResult(res)
                        refresh()
                    }
                }
            }
            if (!b.isRemote) {
                add("Hapus branch") { deleteBranch(r, b, false) }
                add("Hapus paksa (belum di-merge)") { deleteBranch(r, b, true) }
            }
        }
        if (acts.isEmpty()) {
            Dialogs.info(ctx, b.name, "Ini branch yang sedang aktif.")
            return
        }
        Dialogs.choose(ctx, b.name, acts.map { it.first }) { acts[it].second() }
    }

    private fun deleteBranch(r: RepoEntry, b: BranchInfo, force: Boolean) {
        Dialogs.confirm(ctx, "Hapus branch?", b.name, "Hapus") {
            git("Hapus branch ${b.name}", { GitRepository.use(r.path) { GitBranch.deleteBranch(it, b.name, force) } }) { refresh() }
        }
    }
}
