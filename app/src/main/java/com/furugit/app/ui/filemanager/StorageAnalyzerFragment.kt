package com.furugit.app.ui.filemanager

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.core.storage.SizeEntry
import com.furugit.app.core.storage.TrashBin
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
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
 * Penganalisis penyimpanan: isi sebuah folder diurutkan menurut ukuran (dengan persentasenya), atau 50 berkas terbesar di
 * seluruh folder itu. Item bisa dibuka di Pengelola File atau dipindah ke Tempat Sampah.
 */
class StorageAnalyzerFragment : BaseFragment() {
    companion object {
        fun of(path: String): StorageAnalyzerFragment {
            val f = StorageAnalyzerFragment()
            val b = Bundle()
            b.putString("path", path)
            f.arguments = b
            return f
        }
    }

    private val pageSize = 50
    private lateinit var dir: File
    private var mode = 0
    private var items: List<SizeEntry> = emptyList()
    private val selected = LinkedHashSet<String>()
    private var page = 0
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
        dir = File(arguments?.getString("path") ?: FileOps.storageRoot().absolutePath)
        content.card(onClick = { pickAncestor() }) {
            sectionLabel(tr("Menganalisis", "Analyzing"))
            label(dir.absolutePath, 13f, mono = true)
            hint(tr("Ketuk untuk memilih folder induk.", "Tap to pick a parent folder."))
        }
        content.hrow {
            button(tr("Isi folder", "Folder contents"), mode != 0) {
                mode = 0
                refresh()
            }
            button(tr("Berkas terbesar", "Largest files"), mode != 1) {
                mode = 1
                refresh()
            }
        }
        listBox = content.card { }
        selected.clear()
        page = 0
        listBox?.hint(tr("Menghitung ukuran…", "Calculating sizes…"))
        val m = mode
        val d = dir
        work({ if (m == 0) FileOps.childSizes(d) else FileOps.largestFiles(d) }) { list ->
            items = list
            renderList()
        }
    }

    override fun handleBack(): Boolean {
        if (selected.isEmpty()) return false
        selected.clear()
        renderList()
        return true
    }

    private fun pickAncestor() {
        val chain = generateSequence(dir) { it.parentFile }.toList()
        Dialogs.choose(ctx, tr("Analisis folder", "Analyze folder"), chain.map { it.absolutePath }) {
            arguments?.putString("path", chain[it].absolutePath)
            refresh()
        }
    }

    private fun iconFor(e: SizeEntry): Int {
        if (e.isDir) return R.drawable.ic_folder_open
        return when (FileOps.kindOf(e.file)) {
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
        if (items.isEmpty()) {
            box.hint(tr("Tidak ada isi.", "Nothing here."))
            return
        }
        val total = items.sumOf { it.size }
        val pages = maxOf(1, (items.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(items.size, from + pageSize)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
        }
        box.selectionHeader(
            (if (mode == 0) tr("Total ", "Total ") + fmtBytes(total) else items.size.toString() + tr(" berkas terbesar", " largest files")) +
                (if (selected.isEmpty()) "" else " · " + selected.size + " " + tr("dipilih", "selected")),
            selected.size == items.size,
            { showMenu(it) },
            { toggleAll() }
        )
        for (e in items.subList(from, to)) {
            val pct = if (mode == 0 && total > 0) String.format("%.1f", e.size * 100f / total) + "% · " else ""
            val where = if (mode == 1) " · " + (e.file.parent ?: "").removePrefix(dir.absolutePath).trimStart('/').ifEmpty { "." } else ""
            box.fileRow(
                iconFor(e), e.file.name, pct + fmtBytes(e.size) + where, "", e.file.absolutePath in selected,
                onClick = { if (selected.isNotEmpty()) toggle(e) else actions(e) },
                onLong = { toggle(e) },
                onCheck = { toggle(e) }
            )
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
            (content.parent as? android.widget.ScrollView)?.post { (content.parent as android.widget.ScrollView).smoothScrollTo(0, 0) }
        }
    }

    private fun toggle(e: SizeEntry) {
        val p = e.file.absolutePath
        if (!selected.remove(p)) selected.add(p)
        renderList()
    }

    private fun toggleAll() {
        if (items.isNotEmpty() && selected.size == items.size) selected.clear() else for (e in items) selected.add(e.file.absolutePath)
        renderList()
    }

    private fun chosen(): List<SizeEntry> = items.filter { it.file.absolutePath in selected }

    private fun showMenu(anchor: View) {
        GlassPopup.show(
            anchor,
            listOf(
                PopupItem(R.drawable.ic_delete, tr("Ke Tempat Sampah", "Move to Trash")) {
                    val c = chosen()
                    if (c.isEmpty()) Dialogs.toast(ctx, tr("Belum ada item dipilih", "No items selected")) else trash(c)
                },
                PopupItem(R.drawable.ic_close, tr("Batal pilih", "Unselect")) {
                    selected.clear()
                    renderList()
                }
            )
        )
    }

    private fun actions(e: SizeEntry) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        if (e.isDir && mode == 0) add(tr("Analisis folder ini", "Analyze this folder")) {
            arguments?.putString("path", e.file.absolutePath)
            refresh()
        }
        add(tr("Tampilkan di Pengelola File", "Show in the File Manager")) {
            FileManagerState.dir = if (e.isDir) e.file else (e.file.parentFile ?: e.file)
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
        add(tr("Pindahkan ke Tempat Sampah", "Move to Trash")) { trash(listOf(e)) }
        Dialogs.choose(ctx, e.file.name + " · " + fmtBytes(e.size), acts.map { it.first }) { acts[it].second() }
    }

    private fun trash(list: List<SizeEntry>) {
        Dialogs.confirm(
            ctx, tr("Pindahkan ", "Move ") + list.size + tr(" item ke Tempat Sampah?", " items to the Trash?"),
            list.take(5).joinToString("\n") { "• " + it.file.name + " · " + fmtBytes(it.size) } + "\n\n" + tr("Bisa dipulihkan selama ${TrashBin.DAYS} hari.", "Can be restored for ${TrashBin.DAYS} days."),
            tr("Pindahkan", "Move")
        ) {
            work({
                var fail = 0
                for (e in list) {
                    try {
                        TrashBin.moveToTrash(e.file)
                    } catch (x: Exception) {
                        fail++
                    }
                }
                fail
            }) { fail ->
                (activity as? MainActivity)?.markOthersDirty(this)
                if (fail > 0) Dialogs.result(ctx, false, fail.toString() + tr(" item gagal dipindahkan.", " items could not be moved."))
                refresh()
            }
        }
    }
}
