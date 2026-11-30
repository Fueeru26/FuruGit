package com.furugit.app.ui.manage

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.tr
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.stash.GitStash
import com.furugit.app.git.status.GitStatus
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.issues.IssuesApi
import com.furugit.app.github.pullrequests.PullRequestsApi
import com.furugit.app.ui.artifacts.ArtifactsCachesFragment
import com.furugit.app.ui.branch.BranchesFragment
import com.furugit.app.ui.compare.CompareFragment
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.MenuDot
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.filemanager.FileManagerFragment
import com.furugit.app.ui.history.HistoryFragment
import com.furugit.app.ui.ignore.IgnoreFragment
import com.furugit.app.ui.issues.IssuesFragment
import com.furugit.app.ui.pullrequests.PullRequestsFragment
import com.furugit.app.ui.reflog.ReflogFragment
import com.furugit.app.ui.releases.ReleasesFragment
import com.furugit.app.ui.repobrowser.RepoBrowserFragment
import com.furugit.app.ui.secrets.SecretsFragment
import com.furugit.app.ui.stash.StashFragment
import com.furugit.app.ui.stats.StatsFragment
import com.furugit.app.ui.sync.SyncFragment
import com.furugit.app.ui.workflows.WorkflowsFragment
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Tab Kelola: daftar menu (judul + keterangan, seperti MenuCard di FuruArc). Tiap menu membuka halaman dalam.
 * Menu baru cukup ditambahkan di [refresh] dan, bila perlu titik merah, di [loadDots].
 */
class ManageFragment : BaseFragment() {
    override val tabPage: Boolean get() = true

    private class Menu(val icon: Int, val title: String, val sub: String, val open: () -> Fragment) {
        val dot = MenuDot()
    }

    override fun refresh() {
        content.removeAllViews()
        val act = requireActivity() as MainActivity
        val stats = Menu(
            R.drawable.ic_chart, tr("Statistik Repo", "Repo Stats"),
            tr("Bintang, bahasa, kontributor, aktivitas commit, traffic, dan ukuran repo.", "Stars, languages, contributors, commit activity, traffic, and repo size.")
        ) { StatsFragment() }
        val repoBrowser = Menu(
            R.drawable.ic_github, tr("Penjelajah Repo", "Repo Browser"),
            tr("Jelajahi isi repository di GitHub per branch atau tag, lihat, cari, edit, dan unduh.", "Browse the repository on GitHub by branch or tag: view, search, edit, and download.")
        ) { RepoBrowserFragment() }
        val files = Menu(
            R.drawable.ic_folder_open, tr("Pengelola File", "File Manager"),
            tr("Jelajahi, salin, pindah, ubah nama, hapus, cari, dan edit file di penyimpanan.", "Browse, copy, move, rename, delete, search, and edit files in your storage.")
        ) { FileManagerFragment() }
        val releases = Menu(
            R.drawable.ic_release, tr("Pengelola Rilis", "Release Manager"),
            tr("Buat dan ubah rilis GitHub, serta unduh, unggah, dan hapus asetnya.", "Create and edit GitHub releases, and download, upload, and delete their assets.")
        ) { ReleasesFragment() }
        val workflows = Menu(
            R.drawable.ic_actions, tr("Pengelola Workflow", "Workflow Manager"),
            tr("Jalankan workflow dengan input, aktifkan atau nonaktifkan, lihat riwayat run, dan edit YAML.", "Run workflows with inputs, enable or disable them, see run history, and edit the YAML.")
        ) { WorkflowsFragment() }
        val artifacts = Menu(
            R.drawable.ic_stash, tr("Pengelola Artefak dan Cache", "Artifact & Cache Manager"),
            tr("Lihat, unduh, dan hapus artefak serta cache GitHub Actions untuk menghemat kuota.", "View, download, and delete GitHub Actions artifacts and caches to save quota.")
        ) { ArtifactsCachesFragment() }
        val compare = Menu(
            R.drawable.ic_branch, tr("Bandingkan", "Compare"),
            tr("Diff dua branch, tag, atau commit, lalu buat PR dari hasilnya.", "Diff two branches, tags, or commits, then create a PR from the result.")
        ) { CompareFragment() }
        val reflog = Menu(
            R.drawable.ic_restore, tr("Reflog & Pemulihan", "Reflog & Recovery"),
            tr("Temukan commit yang hilang setelah Reset atau Undo, lalu pulihkan jadi branch.", "Find commits lost after a Reset or Undo, then recover them as a branch.")
        ) { ReflogFragment() }
        val secrets = Menu(
            R.drawable.ic_secret, tr("Secrets & Variabel", "Secrets & Variables"),
            tr("Kelola secrets (terenkripsi) dan variabel GitHub Actions repository ini.", "Manage this repository's GitHub Actions secrets (encrypted) and variables.")
        ) { SecretsFragment() }
        val branch = Menu(
            R.drawable.ic_branch, "Branch",
            tr("Lihat, buat, pindah, merge, dan hapus branch.", "View, create, switch, merge, and delete branches.")
        ) { BranchesFragment() }
        val stash = Menu(
            R.drawable.ic_stash, "Stash",
            tr("Simpan perubahan sementara, lalu terapkan lagi nanti.", "Set changes aside for now and apply them again later.")
        ) { StashFragment() }
        val history = Menu(
            R.drawable.ic_history, tr("Riwayat Commit", "Commit History"),
            tr("Lihat commit, Revert, Cherry-pick, Reset, dan Tag.", "Browse commits, Revert, Cherry-pick, Reset, and Tag.")
        ) { HistoryFragment() }
        val sync = Menu(
            R.drawable.ic_sync, "Sinkronisasi",
            tr("Fetch, Pull, dan Push dengan remote, serta kelola daftar remote.", "Fetch, Pull, and Push with a remote, and manage the list of remotes.")
        ) { SyncFragment() }
        val prs = Menu(
            R.drawable.ic_pr, tr("Pengelola PR", "PR Manager"),
            tr("Lihat, buat, merge, dan tutup pull request di GitHub.", "View, create, merge, and close pull requests on GitHub.")
        ) { PullRequestsFragment() }
        val issues = Menu(
            R.drawable.ic_issue, tr("Masalah", "Issues"),
            tr("Lihat, buat, komentari, dan tutup issue di GitHub.", "View, create, comment on, and close issues on GitHub.")
        ) { IssuesFragment() }
        val ignore = Menu(
            R.drawable.ic_ignore, tr("Ignore & Atribut", "Ignore & Attributes"),
            tr("Ubah .gitignore dan .gitattributes, serta lepas file yang sudah ter-track.", "Edit .gitignore and .gitattributes, and untrack files that are already tracked.")
        ) { IgnoreFragment() }
        for (m in listOf(stats, repoBrowser, files, releases, workflows, artifacts, secrets, sync, branch, stash, prs, history, compare, reflog, issues, ignore)) {
            content.rowCard(m.icon, m.title, m.sub, onClick = { act.push(m.open(), m.title) }, dot = m.dot)
        }
        loadDots(branch, stash, sync, prs, issues, ignore)
    }

    /**
     * Titik merah penanda ada yang perlu diperhatikan. Yang lokal dihitung dulu (cepat); PR dan masalah terbuka
     * ditanyakan ke GitHub di latar belakang, dan diam-diam diabaikan bila gagal (mis. tanpa internet atau tanpa akun).
     */
    private fun loadDots(branch: Menu, stash: Menu, sync: Menu, prs: Menu, issues: Menu, ignore: Menu) {
        val r = RepoStore.active() ?: return
        val scope = viewLifecycleOwner.lifecycleScope
        scope.launch {
            try {
                val (st, stashes) = GitRepository.use(r.path) { g -> Pair(GitStatus.status(g), GitStash.stashList(g)) }
                if (view == null) return@launch
                branch.dot.set(st.isMerging || st.conflicts.isNotEmpty())
                stash.dot.set(stashes.isNotEmpty())
                sync.dot.set(st.hasTracking && (st.ahead > 0 || st.behind > 0))
                ignore.dot.set(!File(r.path, ".gitignore").exists())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
            }
        }
        scope.launch {
            try {
                val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), "PR", "Pull requests")
                val has = PullRequestsApi.hasOpen(gh)
                if (view != null) prs.dot.set(has)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
            }
        }
        scope.launch {
            try {
                val gh = GhRest.repoFor(GitRemote.remoteUrl(r.path), "Issues", "Issues")
                val has = IssuesApi.hasOpen(gh)
                if (view != null) issues.dot.set(has)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
            }
        }
    }
}
