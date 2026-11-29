package com.furugit.app.ui.notifications

import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.L
import com.furugit.app.core.common.tr
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.stash.GitStash
import com.furugit.app.git.status.GitStatus
import com.furugit.app.github.actions.ActionsApi
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.issues.IssuesApi
import com.furugit.app.github.pullrequests.PullRequestsApi
import com.furugit.app.github.releases.UpdateChecker
import com.furugit.app.github.releases.UpdateState
import com.furugit.app.ui.branch.BranchesFragment
import com.furugit.app.ui.issues.IssuesFragment
import com.furugit.app.ui.pullrequests.PullRequestsFragment
import com.furugit.app.ui.settings.SettingsHomeFragment
import com.furugit.app.ui.stash.StashFragment
import com.furugit.app.ui.sync.SyncFragment
import kotlinx.coroutines.CancellationException

/** Satu notifikasi: [key] berubah bila isinya berubah (supaya titik merah muncul lagi); [open] membuka halaman terkait. */
class Notice(val key: String, val icon: Int, val title: String, val sub: String, val open: (MainActivity) -> Unit)

/**
 * Pusat notifikasi: hal-hal yang butuh perhatian untuk repository aktif (perubahan belum di-commit, merge belum selesai,
 * commit belum di-push atau di-pull, stash, PR dan masalah terbuka, run terakhir gagal) serta pembaruan FuruGit.
 * Bagian lokal dihitung langsung; bagian GitHub diambil di latar belakang dan diabaikan diam-diam bila gagal.
 */
object NotificationCenter {
    var items: List<Notice> = emptyList()
        private set
    private val seen = HashSet<String>()
    var onChanged: (() -> Unit)? = null
    private var last = 0L
    private var busy = false

    val hasUnseen: Boolean get() = items.any { it.key !in seen }

    fun markSeen() {
        for (n in items) seen.add(n.key)
        onChanged?.invoke()
    }

    suspend fun refresh(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (busy || (!force && now - last < 90_000)) return
        busy = true
        last = now
        try {
            val out = ArrayList<Notice>()
            val up = UpdateChecker.state
            if (up is UpdateState.Available) {
                out.add(
                    Notice("update:" + up.info.tag, R.drawable.ic_download, tr("Pembaruan FuruGit tersedia", "FuruGit update available"), up.info.name.ifBlank { up.info.tag }) { a ->
                        a.push(SettingsHomeFragment(), tr("Pengaturan", "Settings"))
                    }
                )
            }
            val r = RepoStore.active()
            if (r != null) {
                local(r, out)
                remote(r, out)
            }
            items = out
        } finally {
            busy = false
            onChanged?.invoke()
        }
    }

    private suspend fun local(r: RepoEntry, out: MutableList<Notice>) {
        try {
            val (st, stashes) = GitRepository.use(r.path) { g -> Pair(GitStatus.status(g), GitStash.stashList(g).size) }
            val changes = st.staged.size + st.unstaged.size
            if (st.isMerging || st.conflicts.isNotEmpty()) {
                out.add(Notice("merge:" + r.path, R.drawable.ic_branch, tr("Merge belum selesai", "Merge not finished"), r.name) { a ->
                    a.push(BranchesFragment(), "Branch")
                })
            }
            if (changes > 0) {
                out.add(Notice("changes:" + r.path + ":" + changes, R.drawable.ic_edit, changes.toString() + tr(" file berubah belum di-commit", " changed files not committed"), r.name) { a ->
                    a.openTab(R.id.nav_changes)
                })
            }
            if (st.hasTracking && st.ahead > 0) {
                out.add(Notice("ahead:" + r.path + ":" + st.ahead, R.drawable.ic_sync, st.ahead.toString() + tr(" commit belum di-push", " commits not pushed"), r.name) { a ->
                    a.push(SyncFragment(), tr("Sinkronisasi", "Synchronization"))
                })
            }
            if (st.hasTracking && st.behind > 0) {
                out.add(Notice("behind:" + r.path + ":" + st.behind, R.drawable.ic_sync, st.behind.toString() + tr(" commit menunggu di-pull", " commits waiting to pull"), r.name) { a ->
                    a.push(SyncFragment(), tr("Sinkronisasi", "Synchronization"))
                })
            }
            if (stashes > 0) {
                out.add(Notice("stash:" + r.path + ":" + stashes, R.drawable.ic_stash, stashes.toString() + tr(" stash tersimpan", " stashes saved"), r.name) { a ->
                    a.push(StashFragment(), "Stash")
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
    }

    private suspend fun remote(r: RepoEntry, out: MutableList<Notice>) {
        val g = try {
            GhRest.repoFor(GitRemote.remoteUrl(r.path), "Notifikasi", "Pull requests")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return
        }
        try {
            val prs = PullRequestsApi.list(g, "open", 1, 5)
            if (prs.isNotEmpty()) {
                out.add(Notice("pr:" + prs.joinToString(",") { it.number.toString() }, R.drawable.ic_pr, prs.size.toString() + (if (prs.size >= 5) "+" else "") + tr(" PR terbuka", " open PRs"), "#" + prs[0].number + " " + prs[0].title) { a ->
                    a.push(PullRequestsFragment(), tr("Pengelola PR", "PR Manager"))
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
        try {
            val iss = IssuesApi.list(g, "open", 1, 10).items
            if (iss.isNotEmpty()) {
                out.add(Notice("issue:" + iss.joinToString(",") { it.number.toString() }, R.drawable.ic_issue, iss.size.toString() + (if (iss.size >= 10) "+" else "") + tr(" masalah terbuka", " open issues"), "#" + iss[0].number + " " + iss[0].title) { a ->
                    a.push(IssuesFragment(), tr("Masalah", "Issues"))
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
        try {
            val run = ActionsApi.runs(g, null, 1).firstOrNull()
            if (run != null && (run.conclusion == "failure" || run.status == "in_progress")) {
                val failed = run.conclusion == "failure"
                out.add(Notice("run:" + run.id + ":" + (run.conclusion ?: run.status), R.drawable.ic_actions,
                    if (failed) tr("Run terakhir gagal", "The latest run failed") else tr("Run sedang berjalan", "A run is in progress"), "#" + run.number + " · " + run.branch) { a ->
                    a.openTab(R.id.nav_actions)
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
    }
}
