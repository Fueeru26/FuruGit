package com.furugit.app.ui.releases

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileOps
import com.furugit.app.data.preferences.Prefs
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.contents.ContentsApi
import com.furugit.app.github.releases.Release
import com.furugit.app.github.releases.ReleaseAsset
import com.furugit.app.github.releases.ReleasesApi
import com.furugit.app.ui.actions.DownloadUi
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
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
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pengelola Rilis: daftar, buat, ubah, publikasikan draf, hapus rilis, serta unduh / unggah / hapus aset. */
class ReleasesFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private var page = 1
    private var gh: GhRepo? = null
    private var uploadTarget: Release? = null
    private val feature get() = tr("Pengelola Rilis", "Release Manager")
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) upload(uri) }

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
        val g = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Contents")
        gh = g
        return g
    }

    override fun refresh() {
        content.removeAllViews()
        gh = null
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        content.button(tr("Rilis baru", "New release")) { newRelease(r) }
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
        foot.hint(tr("Memuat rilis…", "Loading releases…"))
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val g = repoOf(r)
                val items = ReleasesApi.list(g, page)
                if (view == null) return@launch
                foot.removeAllViews()
                if (items.isEmpty() && page == 1) foot.hint(tr("Belum ada rilis.", "No releases yet."))
                for (rel in items) addCard(g, list, rel)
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

    private fun statusOf(rel: Release): String = when {
        rel.draft -> tr("Draf", "Draft")
        rel.prerelease -> "Pre-release"
        else -> tr("Rilis", "Release")
    }

    private fun addCard(g: GhRepo, list: LinearLayout, rel: Release) {
        list.rowCard(
            R.drawable.ic_release, rel.name.ifBlank { rel.tag },
            rel.tag + " · " + statusOf(rel) + " · " + fmtTime(rel.time) + " · " + rel.assets.size + " " + tr("aset", "assets"),
            onClick = { actions(g, rel) }
        )
    }

    private fun actions(g: GhRepo, rel: Release) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        add(tr("Lihat detail", "View details")) { detail(rel) }
        add(tr("Ubah rilis", "Edit release")) { edit(g, rel) }
        if (rel.draft) add(tr("Publikasikan", "Publish")) { publish(g, rel) }
        add(tr("Aset (unduh / hapus)", "Assets (download / delete)")) { assets(g, rel) }
        add(tr("Unggah aset", "Upload an asset")) {
            uploadTarget = rel
            picker.launch(arrayOf("*/*"))
        }
        add(tr("Hapus rilis", "Delete release")) { delete(g, rel) }
        add(tr("Buka di GitHub", "Open on GitHub")) { ctx.openLink(rel.url) }
        add(tr("Salin tautan", "Copy link")) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("url", rel.url))
            Dialogs.toast(ctx, tr("Tautan disalin.", "Link copied."))
        }
        Dialogs.choose(ctx, rel.name.ifBlank { rel.tag }, acts.map { it.first }) { acts[it].second() }
    }

    private fun detail(rel: Release) {
        val sb = StringBuilder()
        sb.append("Tag: ").append(rel.tag).append("\n")
        sb.append(statusOf(rel)).append(" · ").append(rel.author).append(" · ").append(fmtTime(rel.time)).append("\n\n")
        sb.append(rel.body.ifBlank { tr("(tanpa catatan)", "(no notes)") }.take(1500))
        if (rel.assets.isNotEmpty()) {
            sb.append("\n\n— ").append(tr("Aset", "Assets")).append(" —")
            for (a in rel.assets) sb.append("\n• ").append(a.name).append(" · ").append(fmtBytes(a.size)).append(" · ").append(a.downloads).append("×")
        }
        Dialogs.info(ctx, rel.name.ifBlank { rel.tag }, sb.toString())
    }

    private fun check(box: LinearLayout, text: String, on: Boolean): CheckBox {
        val c = CheckBox(ctx)
        c.text = text
        c.isChecked = on
        box.addView(c)
        return c
    }

    private fun newRelease(r: RepoEntry) {
        work({
            val g = repoOf(r)
            Triple(g, ContentsApi.refs(g).branches, ContentsApi.defaultBranch(g))
        }) { (g, found, def) ->
            val branches = if (found.isEmpty()) listOf(def) else found
            var target = branches.indexOf(def).coerceAtLeast(0)
            var etTag: EditText? = null
            var etTitle: EditText? = null
            var etBody: EditText? = null
            var cbPre: CheckBox? = null
            var cbDraft: CheckBox? = null
            var cbAuto: CheckBox? = null
            Dialogs.form(ctx, tr("Rilis baru", "New release"), tr("Buat", "Create"), { box ->
                etTag = box.input(tr("Tag (mis. v1.0.0)", "Tag (e.g. v1.0.0)"))
                box.label(tr("Dari branch (bila tag belum ada)", "From branch (if the tag does not exist)"), 13f, dim = true)
                box.dropdown(branches, target) { target = it }
                etTitle = box.input(tr("Judul rilis (opsional)", "Release title (optional)"))
                etBody = box.input(tr("Catatan rilis (opsional)", "Release notes (optional)"), "", true)
                cbAuto = check(box, tr("Buat catatan rilis otomatis", "Generate release notes"), false)
                cbPre = check(box, "Pre-release", false)
                cbDraft = check(box, tr("Simpan sebagai draf", "Save as draft"), false)
            }) {
                val tag = etTag?.text?.toString()?.trim().orEmpty()
                if (tag.isEmpty() || tag.contains(' ')) {
                    Dialogs.toast(ctx, tr("Tag wajib diisi dan tanpa spasi", "A tag is required and cannot contain spaces"))
                } else {
                    val title = etTitle?.text?.toString()?.trim().orEmpty()
                    val body = etBody?.text?.toString()?.trim().orEmpty()
                    val draft = cbDraft?.isChecked ?: false
                    val pre = cbPre?.isChecked ?: false
                    val auto = cbAuto?.isChecked ?: false
                    val from = branches[target]
                    work({ ReleasesApi.create(g, tag, from, title, body, draft, pre, auto) }) { refresh() }
                }
            }
        }
    }

    private fun edit(g: GhRepo, rel: Release) {
        var etTitle: EditText? = null
        var etBody: EditText? = null
        var cbPre: CheckBox? = null
        Dialogs.form(ctx, tr("Ubah rilis", "Edit release") + " " + rel.tag, tr("Simpan", "Save"), { box ->
            etTitle = box.input(tr("Judul rilis", "Release title"), rel.name)
            etBody = box.input(tr("Catatan rilis", "Release notes"), rel.body, true)
            cbPre = check(box, "Pre-release", rel.prerelease)
        }) {
            val title = etTitle?.text?.toString()?.trim().orEmpty()
            val body = etBody?.text?.toString().orEmpty()
            val pre = cbPre?.isChecked ?: false
            work({ ReleasesApi.update(g, rel.id, title, body, null, pre) }) { refresh() }
        }
    }

    private fun publish(g: GhRepo, rel: Release) {
        sure(tr("Publikasikan rilis?", "Publish the release?"), rel.tag, tr("Publikasikan", "Publish")) {
            work({ ReleasesApi.update(g, rel.id, null, null, false, null) }) { refresh() }
        }
    }

    private fun delete(g: GhRepo, rel: Release) {
        Dialogs.confirm(
            ctx, tr("Hapus rilis?", "Delete the release?"),
            rel.tag + "\n\n" + tr("Tag Git-nya tidak ikut terhapus.", "The Git tag is not deleted."), tr("Hapus", "Delete")
        ) {
            work({ ReleasesApi.delete(g, rel.id) }) { refresh() }
        }
    }

    private fun assets(g: GhRepo, rel: Release) {
        if (rel.assets.isEmpty()) {
            Dialogs.toast(ctx, tr("Rilis ini belum punya aset.", "This release has no assets."))
            return
        }
        Dialogs.choose(ctx, tr("Aset", "Assets"), rel.assets.map { it.name + " · " + fmtBytes(it.size) }) { n ->
            val a = rel.assets[n]
            Dialogs.choose(ctx, a.name, listOf(tr("Unduh ke Folder Output", "Download to the Output Folder"), tr("Hapus aset", "Delete asset"))) { which ->
                if (which == 0) downloadAsset(g, a) else deleteAsset(g, a)
            }
        }
    }

    private fun downloadAsset(g: GhRepo, a: ReleaseAsset) {
        val dir = Prefs.downloadDir
        if (dir.isBlank()) {
            DownloadUi.noFolder(ctx)
            return
        }
        work({
            val dest = FileOps.uniqueFile(File(dir), a.name)
            ReleasesApi.downloadAsset(g, a.id, dest)
            dest
        }) { dest -> Dialogs.result(ctx, true, tr("Tersimpan: ", "Saved: ") + dest.absolutePath) }
    }

    private fun deleteAsset(g: GhRepo, a: ReleaseAsset) {
        Dialogs.confirm(ctx, tr("Hapus aset?", "Delete the asset?"), a.name, tr("Hapus", "Delete")) {
            work({ ReleasesApi.deleteAsset(g, a.id) }) { refresh() }
        }
    }

    private fun upload(uri: Uri) {
        val rel = uploadTarget ?: return
        val g = gh ?: return
        work({
            val resolver = ctx.contentResolver
            var name = "asset"
            resolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) name = c.getString(i)
            }
            val tmp = File(ctx.cacheDir, "upload/$name")
            withContext(Dispatchers.IO) {
                tmp.parentFile?.mkdirs()
                resolver.openInputStream(uri)?.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
            }
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            try {
                ReleasesApi.uploadAsset(g, rel.id, tmp, name, mime)
            } finally {
                tmp.delete()
            }
        }) { a ->
            Dialogs.toast(ctx, tr("Terunggah: ", "Uploaded: ") + a.name)
            refresh()
        }
    }
}
