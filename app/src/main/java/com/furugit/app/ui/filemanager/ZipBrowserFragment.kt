package com.furugit.app.ui.filemanager

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtShort
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.Conflict
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.core.storage.ZipChild
import com.furugit.app.core.storage.ZipEntryInfo
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.FolderPicker
import com.furugit.app.ui.components.GlassPopup
import com.furugit.app.ui.components.PopupItem
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.fileRow
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.components.selectionHeader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Menjelajah isi ZIP tanpa mengekstrak. Entri bisa dibuka (pratinjau), disalin atau dipotong ke papan klip File Manager
 * (lalu Tempel di folder tujuan), diekstrak, atau dihapus dari ZIP. Daftar dibagi 50 item per halaman.
 */
class ZipBrowserFragment : BaseFragment() {
    companion object {
        fun of(path: String): ZipBrowserFragment {
            val f = ZipBrowserFragment()
            val b = Bundle()
            b.putString("path", path)
            f.arguments = b
            return f
        }
    }

    private val st = FileManagerState
    private val pageSize = 50
    private lateinit var zip: File
    private var entries: List<ZipEntryInfo>? = null
    private var prefix = ""
    private var page = 0
    private val selected = LinkedHashSet<String>()
    private var shown: List<ZipChild> = emptyList()
    private var listBox: LinearLayout? = null

    private fun <T> work(block: () -> T, onDone: (T) -> Unit) {
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val r = withContext(Dispatchers.IO) { block() }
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

    override fun refresh() {
        content.removeAllViews()
        zip = File(arguments?.getString("path") ?: "")
        content.card(onClick = { pickAncestor() }) {
            sectionLabel(tr("Isi arsip", "Archive contents"))
            label(zip.name, 15f, bold = true)
            label("/" + prefix, 13f, mono = true)
            hint(tr("Ketuk untuk pindah ke folder induk.", "Tap to jump to a parent folder."))
        }
        content.hrow {
            button(tr("Naik", "Up"), true) { goUp() }
            button(tr("Ekstrak semua", "Extract all"), true) { extractAll() }
        }
        listBox = content.card { }
        load()
    }

    override fun handleBack(): Boolean {
        if (selected.isNotEmpty()) {
            selected.clear()
            renderList()
            return true
        }
        if (prefix.isNotEmpty()) {
            goDir(prefix.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" })
            return true
        }
        return false
    }

    private fun load() {
        val cached = entries
        if (cached != null) {
            renderList()
            return
        }
        work({ FileOps.archiveEntries(zip) }) { list ->
            entries = list
            renderList()
        }
    }

    private fun goDir(p: String) {
        prefix = p
        page = 0
        selected.clear()
        refresh()
    }

    private fun goUp() {
        if (prefix.isEmpty()) Dialogs.toast(ctx, tr("Sudah di akar ZIP", "Already at the ZIP root"))
        else goDir(prefix.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" })
    }

    private fun pickAncestor() {
        val chain = ArrayList<String>()
        var p = prefix
        while (true) {
            chain.add(p)
            if (p.isEmpty()) break
            p = p.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        }
        Dialogs.choose(ctx, tr("Pindah ke folder", "Go to folder"), chain.map { "/" + it }) { goDir(chain[it]) }
    }

    private fun iconFor(c: ZipChild): Int {
        if (c.isDir) return R.drawable.ic_folder_open
        return when (FileOps.kindOf(File(c.name))) {
        FileKind.TEXT -> R.drawable.ic_text
        FileKind.IMAGE -> R.drawable.ic_image
        FileKind.AUDIO -> R.drawable.ic_audio
        FileKind.VIDEO -> R.drawable.ic_video
        FileKind.ZIP -> R.drawable.ic_stash
        else -> R.drawable.ic_file
        }
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        val all = entries ?: return
        val children = FileOps.zipChildren(all, prefix)
        val list = children.filter { it.isDir }.sortedBy { it.name.lowercase() } + children.filter { !it.isDir }.sortedBy { it.name.lowercase() }
        shown = list
        if (list.isEmpty()) {
            box.hint(tr("Folder ini kosong.", "This folder is empty."))
            return
        }
        val pages = maxOf(1, (list.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(list.size, from + pageSize)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
        }
        box.selectionHeader(
            if (selected.isEmpty()) list.size.toString() + " item" else selected.size.toString() + " " + tr("dipilih", "selected") + " · " + list.size + " item",
            list.isNotEmpty() && selected.size == list.size,
            { showMenu(it) },
            { toggleAll() }
        )
        for (c in list.subList(from, to)) {
            val meta = if (c.isDir) c.count.toString() + " item" else fmtBytes(c.size)
            box.fileRow(
                iconFor(c), c.name, meta, if (c.time > 0) fmtShort(c.time) else "", c.path in selected,
                onClick = { if (selected.isNotEmpty()) toggle(c) else tap(c) },
                onLong = { toggle(c) },
                onCheck = { toggle(c) }
            )
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
            (content.parent as? android.widget.ScrollView)?.post { (content.parent as android.widget.ScrollView).smoothScrollTo(0, 0) }
        }
    }

    private fun toggle(c: ZipChild) {
        if (!selected.remove(c.path)) selected.add(c.path)
        renderList()
    }

    private fun toggleAll() {
        if (shown.isNotEmpty() && selected.size == shown.size) selected.clear() else for (c in shown) selected.add(c.path)
        renderList()
    }

    private fun needSelection(block: (List<String>) -> Unit) {
        if (selected.isEmpty()) Dialogs.toast(ctx, tr("Belum ada item dipilih", "No items selected")) else block(selected.toList())
    }

    private fun showMenu(anchor: View) {
        GlassPopup.show(
            anchor,
            listOf(
                PopupItem(R.drawable.ic_copy, tr("Salin", "Copy")) { needSelection { toClip(it, false) } },
                PopupItem(R.drawable.ic_cut, tr("Potong", "Cut")) { needSelection { if (readOnly()) rarNote() else toClip(it, true) } },
                PopupItem(R.drawable.ic_download, tr("Ekstrak ke…", "Extract to…")) { needSelection { pickExtractTarget(it) } },
                PopupItem(R.drawable.ic_delete, tr("Hapus dari arsip", "Delete from the archive")) { needSelection { if (readOnly()) rarNote() else removeFromZip(it) } },
                PopupItem(R.drawable.ic_close, tr("Batal pilih", "Unselect")) {
                    selected.clear()
                    renderList()
                }
            ),
            260
        )
    }

    private fun toClip(paths: List<String>, cut: Boolean) {
        st.clipPaths = emptyList()
        st.clipZip = zip.absolutePath
        st.clipZipPaths = paths
        st.clipCut = cut
        selected.clear()
        Dialogs.toast(
            ctx,
            (if (cut) tr("Dipotong: ", "Cut: ") else tr("Disalin: ", "Copied: ")) + paths.size + tr(" item. Buka folder tujuan di Pengelola File lalu Tempel.", " items. Open the target folder in the File Manager and Paste.")
        )
        renderList()
    }

    private fun readOnly(): Boolean = FileOps.isRar(zip)

    private fun rarNote() {
        Dialogs.toast(ctx, tr("Arsip RAR hanya bisa dibaca; Potong dan Hapus tidak tersedia.", "RAR archives are read-only; Cut and Delete are not available."))
    }

    /** Memilih folder tujuan lewat jendela penyimpanan, lalu mengekstrak entri terpilih ke sana. */
    private fun pickExtractTarget(paths: List<String>) {
        FolderPicker.pick(ctx, zip.parentFile ?: FileOps.storageRoot(), tr("Ekstrak ke folder", "Extract to folder"), true) { dest -> extract(paths, dest) }
    }

    private fun extract(paths: List<String>, target: File) {
        work({ FileOps.archiveExtract(zip, paths, target, Conflict.RENAME) }) { n ->
            selected.clear()
            (activity as? MainActivity)?.markOthersDirty(this)
            Dialogs.toast(ctx, n.toString() + tr(" berkas diekstrak ke ", " files extracted to ") + target.name)
            renderList()
        }
    }

    private fun extractAll() {
        val target = zip.parentFile ?: return
        work({
            val out = FileOps.uniqueFile(target, zip.nameWithoutExtension)
            FileOps.extractAll(zip, out)
            out
        }) { out ->
            (activity as? MainActivity)?.markOthersDirty(this)
            Dialogs.toast(ctx, tr("Diekstrak ke ", "Extracted to ") + out.name)
        }
    }

    private fun removeFromZip(paths: List<String>) {
        Dialogs.confirm(
            ctx, tr("Hapus dari ZIP?", "Delete from the ZIP?"),
            paths.size.toString() + " item\n\n" + tr("ZIP ditulis ulang tanpa item ini. Tidak bisa dikembalikan.", "The ZIP is rewritten without these items. This cannot be undone."), tr("Hapus", "Delete")
        ) {
            work({ FileOps.zipRemove(zip, paths) }) {
                selected.clear()
                entries = null
                (activity as? MainActivity)?.markOthersDirty(this)
                load()
            }
        }
    }

    /** Membuka entri: diekstrak ke cache lalu dipratinjau sesuai jenisnya. */
    private fun tap(c: ZipChild) {
        if (c.isDir) {
            goDir(c.path)
            return
        }
        val dest = File(ctx.cacheDir, "zipview/" + zip.nameWithoutExtension)
        work({
            FileOps.archiveExtract(zip, listOf(c.path), dest, Conflict.OVERWRITE)
            File(dest, c.name)
        }) { f ->
            val a = requireActivity() as MainActivity
            when (FileOps.kindOf(f)) {
                FileKind.TEXT -> a.push(TextEditorFragment.of(f.absolutePath, true), c.name)
                FileKind.IMAGE, FileKind.AUDIO, FileKind.VIDEO -> a.push(MediaPreviewFragment.of(f.absolutePath), c.name)
                else -> FileIntents.open(ctx, f)
            }
        }
    }
}
