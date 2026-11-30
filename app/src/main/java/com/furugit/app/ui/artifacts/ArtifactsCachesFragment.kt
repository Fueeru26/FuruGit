package com.furugit.app.ui.artifacts

import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.L
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtShort
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileOps
import com.furugit.app.data.preferences.Prefs
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.artifacts.ArtifactsApi
import com.furugit.app.github.artifacts.CacheInfo
import com.furugit.app.github.artifacts.CachesApi
import com.furugit.app.github.artifacts.RepoArtifact
import com.furugit.app.ui.actions.DownloadUi
import com.furugit.app.ui.actions.RunLogFragment
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Pengelola Artefak dan Cache: lihat, unduh, dan hapus artefak serta cache GitHub Actions (hemat kuota penyimpanan). */
class ArtifactsCachesFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private var tab = 0
    private var page = 1
    private var gh: GhRepo? = null
    private var loadedBytes = 0L
    private var loadedCount = 0
    private val feature get() = tr("Pengelola Artefak dan Cache", "Artifact & Cache Manager")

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

    private suspend fun repoOf(r: RepoEntry): GhRepo {
        gh?.let { return it }
        val g = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Actions")
        gh = g
        return g
    }

    override fun refresh() {
        content.removeAllViews()
        gh = null
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.hrow {
            button(tr("Artefak", "Artifacts"), tab != 0) {
                tab = 0
                refresh()
            }
            button("Cache", tab != 1) {
                tab = 1
                refresh()
            }
        }
        val summary = LinearLayout(ctx)
        summary.orientation = LinearLayout.VERTICAL
        content.addView(summary, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        if (tab == 0) {
            content.button(tr("Hapus artefak kedaluwarsa", "Delete expired artifacts"), true) { deleteExpired(r) }
        } else {
            content.button(tr("Hapus semua cache", "Delete all caches"), true) { deleteAllCaches(r) }
        }
        val list = LinearLayout(ctx)
        list.orientation = LinearLayout.VERTICAL
        list.clipChildren = false
        content.addView(list, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        val foot = LinearLayout(ctx)
        foot.orientation = LinearLayout.VERTICAL
        content.addView(foot, LinearLayout.LayoutParams(MATCH, WRAP))
        page = 1
        loadedBytes = 0L
        loadedCount = 0
        load(r, summary, list, foot)
    }

    private fun load(r: RepoEntry, summary: LinearLayout, list: LinearLayout, foot: LinearLayout) {
        val act = requireActivity() as MainActivity
        foot.removeAllViews()
        foot.hint(tr("Memuat…", "Loading…"))
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val g = repoOf(r)
                if (tab == 0) {
                    val items = ArtifactsApi.listAll(g, page)
                    if (view == null) return@launch
                    foot.removeAllViews()
                    loadedCount += items.size
                    loadedBytes += items.sumOf { it.size }
                    summary.removeAllViews()
                    summary.card {
                        label(loadedCount.toString() + tr(" artefak dimuat", " artifacts loaded"), 15f, bold = true)
                        label(tr("Total ukuran (yang dimuat): ", "Total size (loaded): ") + fmtBytes(loadedBytes), 13f, dim = true)
                    }
                    if (items.isEmpty() && page == 1) foot.hint(tr("Belum ada artefak.", "No artifacts yet."))
                    for (a in items) {
                        list.rowCard(
                            R.drawable.ic_stash, a.name,
                            fmtBytes(a.size) + (if (a.expired) " · " + tr("kedaluwarsa", "expired") else "") + " · run #" + a.runId +
                                (if (a.branch.isNotEmpty()) " · " + a.branch else "") + " · " + fmtShort(a.created),
                            onClick = { artifactActions(g, a) }
                        )
                    }
                    if (items.size >= 30) foot.button(tr("Muat lebih banyak", "Load more"), true) {
                        page++
                        load(r, summary, list, foot)
                    }
                } else {
                    val usage = if (page == 1) CachesApi.usage(g) else null
                    val items = CachesApi.list(g, page)
                    if (view == null) return@launch
                    foot.removeAllViews()
                    if (usage != null) {
                        summary.removeAllViews()
                        summary.card {
                            label(usage.count.toString() + " cache · " + fmtBytes(usage.bytes), 15f, bold = true)
                            label(tr("Batas GitHub: 10 GB per repository; cache lama dibuang otomatis.", "GitHub limit: 10 GB per repository; old caches are evicted automatically."), 13f, dim = true)
                        }
                    }
                    if (items.isEmpty() && page == 1) foot.hint(tr("Belum ada cache.", "No caches yet."))
                    for (c in items) {
                        list.rowCard(
                            R.drawable.ic_restore, c.key,
                            fmtBytes(c.size) + " · " + c.ref + " · " + tr("dipakai ", "used ") + fmtShort(c.lastAccessed),
                            onClick = { cacheActions(g, c) }
                        )
                    }
                    if (items.size >= 30) foot.button(tr("Muat lebih banyak", "Load more"), true) {
                        page++
                        load(r, summary, list, foot)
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

    private fun artifactActions(g: GhRepo, a: RepoArtifact) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        if (!a.expired) add(tr("Unduh ke Folder Output", "Download to the Output Folder")) { download(g, a) }
        if (a.runId != 0L) add(tr("Lihat log run", "View the run log")) {
            val f = RunLogFragment()
            f.arguments = Bundle().apply { putLong("run", a.runId) }
            (requireActivity() as MainActivity).push(f, tr("Log run", "Run log") + " #" + a.runId)
        }
        add(tr("Hapus", "Delete")) {
            Dialogs.confirm(ctx, tr("Hapus artefak?", "Delete the artifact?"), a.name + " · " + fmtBytes(a.size), tr("Hapus", "Delete")) {
                work({ ArtifactsApi.delete(g, a.id) }) { refresh() }
            }
        }
        Dialogs.choose(ctx, a.name, acts.map { it.first }) { acts[it].second() }
    }

    private fun download(g: GhRepo, a: RepoArtifact) {
        val dir = Prefs.downloadDir
        if (dir.isBlank()) {
            DownloadUi.noFolder(ctx)
            return
        }
        work({
            val dest = FileOps.uniqueFile(File(dir), a.name + ".zip")
            ArtifactsApi.downloadTo(g, ArtifactsApi.zipUrl(g, a.id), dest) { }
            dest
        }) { dest -> Dialogs.result(ctx, true, tr("Tersimpan: ", "Saved: ") + dest.absolutePath) }
    }

    private fun deleteExpired(r: RepoEntry) {
        Dialogs.confirm(
            ctx, tr("Hapus artefak kedaluwarsa?", "Delete expired artifacts?"),
            tr("Artefak yang sudah kedaluwarsa dihapus dari daftar (maksimal 300 yang terbaru diperiksa).", "Expired artifacts are removed from the list (up to the 300 latest are checked)."), tr("Hapus", "Delete")
        ) {
            work({
                val g = repoOf(r)
                var n = 0
                for (p in 1..10) {
                    val items = ArtifactsApi.listAll(g, p)
                    if (items.isEmpty()) break
                    for (a in items) if (a.expired) {
                        ArtifactsApi.delete(g, a.id)
                        n++
                    }
                    if (items.size < 30) break
                }
                n
            }) { n ->
                Dialogs.toast(ctx, n.toString() + tr(" artefak dihapus", " artifacts deleted"))
                refresh()
            }
        }
    }

    private fun cacheActions(g: GhRepo, c: CacheInfo) {
        Dialogs.choose(ctx, c.key, listOf(tr("Detail", "Details"), tr("Hapus", "Delete"))) {
            if (it == 0) {
                Dialogs.info(
                    ctx, "Cache",
                    c.key + "\n\n" + tr("Ukuran: ", "Size: ") + fmtBytes(c.size) + "\nRef: " + c.ref + "\n" + tr("Dibuat: ", "Created: ") + fmtTime(c.created) +
                        "\n" + tr("Terakhir dipakai: ", "Last used: ") + fmtTime(c.lastAccessed)
                )
            } else {
                Dialogs.confirm(ctx, tr("Hapus cache?", "Delete the cache?"), c.key, tr("Hapus", "Delete")) {
                    work({ CachesApi.delete(g, c.id) }) { refresh() }
                }
            }
        }
    }

    private fun deleteAllCaches(r: RepoEntry) {
        Dialogs.confirm(
            ctx, tr("Hapus semua cache?", "Delete all caches?"),
            tr("Build berikutnya akan lebih lambat sampai cache dibuat ulang.", "The next builds will be slower until the caches are rebuilt."), tr("Hapus", "Delete")
        ) {
            work({ CachesApi.deleteAll(repoOf(r)) }) { n ->
                Dialogs.toast(ctx, n.toString() + tr(" cache dihapus", " caches deleted"))
                refresh()
            }
        }
    }
}
