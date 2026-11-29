package com.furugit.app.ui.filemanager

import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtShort
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.core.storage.TrashBin
import com.furugit.app.core.storage.TrashItem
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.GlassPopup
import com.furugit.app.ui.components.PopupItem
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.fileRow
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.selectionHeader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tempat Sampah: pulihkan satu atau semua item, atau hapus permanen. Item dihapus otomatis setelah 30 hari. */
class TrashFragment : BaseFragment() {
    private val pageSize = 50
    private var items: List<TrashItem> = emptyList()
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
        content.hint(
            tr(
                "Item yang dihapus dari Pengelola File dipindah ke sini dan dihapus permanen otomatis setelah ${TrashBin.DAYS} hari.",
                "Items deleted in the File Manager are moved here and deleted for good automatically after ${TrashBin.DAYS} days."
            )
        )
        content.hrow {
            button(tr("Pulihkan semua", "Restore all")) { restoreAll() }
            button(tr("Kosongkan sampah", "Empty the trash"), true) { emptyTrash() }
        }
        listBox = content.card { }
        load()
    }

    override fun handleBack(): Boolean {
        if (selected.isEmpty()) return false
        selected.clear()
        renderList()
        return true
    }

    private fun load() {
        work({
            TrashBin.purgeExpired()
            TrashBin.list()
        }) { list ->
            items = list
            val ids = list.map { it.id }.toSet()
            selected.retainAll(ids)
            renderList()
        }
    }

    private fun iconFor(i: TrashItem): Int {
        if (i.isDir) return R.drawable.ic_folder_open
        return when (FileOps.kindOf(File(i.name))) {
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
            box.hint(tr("Tempat Sampah kosong.", "The trash is empty."))
            return
        }
        val pages = maxOf(1, (items.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(items.size, from + pageSize)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
        }
        val total = items.sumOf { it.size }
        box.selectionHeader(
            if (selected.isEmpty()) items.size.toString() + " item · " + fmtBytes(total)
            else selected.size.toString() + " " + tr("dipilih", "selected") + " · " + items.size + " item",
            items.isNotEmpty() && selected.size == items.size,
            { showMenu(it) },
            { toggleAll() }
        )
        for (i in items.subList(from, to)) {
            box.fileRow(
                iconFor(i), i.name,
                fmtBytes(i.size) + " · " + tr("sisa ", "") + i.daysLeft() + tr(" hari", " days left"), fmtShort(i.trashedAt), i.id in selected,
                onClick = { if (selected.isNotEmpty()) toggle(i) else actions(i) },
                onLong = { toggle(i) },
                onCheck = { toggle(i) }
            )
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
            (content.parent as? android.widget.ScrollView)?.post { (content.parent as android.widget.ScrollView).smoothScrollTo(0, 0) }
        }
    }

    private fun toggle(i: TrashItem) {
        if (!selected.remove(i.id)) selected.add(i.id)
        renderList()
    }

    private fun toggleAll() {
        if (items.isNotEmpty() && selected.size == items.size) selected.clear() else for (i in items) selected.add(i.id)
        renderList()
    }

    private fun chosen(): List<TrashItem> = items.filter { it.id in selected }

    private fun showMenu(anchor: View) {
        GlassPopup.show(
            anchor,
            listOf(
                PopupItem(R.drawable.ic_restore, tr("Pulihkan", "Restore")) { needSelection { restore(it) } },
                PopupItem(R.drawable.ic_delete, tr("Hapus permanen", "Delete forever")) { needSelection { deleteForever(it) } },
                PopupItem(R.drawable.ic_close, tr("Batal pilih", "Unselect")) {
                    selected.clear()
                    renderList()
                }
            )
        )
    }

    private fun needSelection(block: (List<TrashItem>) -> Unit) {
        val c = chosen()
        if (c.isEmpty()) Dialogs.toast(ctx, tr("Belum ada item dipilih", "No items selected")) else block(c)
    }

    private fun actions(i: TrashItem) {
        val acts = listOf(tr("Pulihkan", "Restore"), tr("Hapus permanen", "Delete forever"), tr("Detail", "Details"))
        Dialogs.choose(ctx, i.name, acts) {
            when (it) {
                0 -> restore(listOf(i))
                1 -> deleteForever(listOf(i))
                else -> Dialogs.info(
                    ctx, i.name,
                    tr("Lokasi asal: ", "Original location: ") + i.originalPath + "\n" + tr("Ukuran: ", "Size: ") + fmtBytes(i.size) + "\n" +
                        tr("Dihapus: ", "Deleted: ") + fmtTime(i.trashedAt) + "\n" + tr("Dihapus permanen dalam ", "Deleted for good in ") + i.daysLeft() + tr(" hari", " days")
                )
            }
        }
    }

    private fun restore(list: List<TrashItem>) {
        work({
            var done = 0
            val failed = ArrayList<String>()
            for (i in list) {
                try {
                    TrashBin.restore(i)
                    done++
                } catch (e: Exception) {
                    failed.add(i.name + ": " + (e.message ?: e.javaClass.simpleName))
                }
            }
            Pair(done, failed)
        }) { (done, failed) ->
            selected.clear()
            (activity as? MainActivity)?.markOthersDirty(this)
            Dialogs.result(
                ctx, failed.isEmpty(),
                tr("Dipulihkan: ", "Restored: ") + done + (if (failed.isEmpty()) "" else "\n\n" + failed.joinToString("\n") { "• $it" })
            )
            load()
        }
    }

    private fun deleteForever(list: List<TrashItem>) {
        Dialogs.confirm(
            ctx, tr("Hapus permanen ", "Delete forever ") + list.size + " item?",
            tr("Tidak bisa dikembalikan.", "This cannot be undone."), tr("Hapus", "Delete")
        ) {
            work({ for (i in list) TrashBin.deletePermanent(i) }) {
                selected.clear()
                load()
            }
        }
    }

    private fun restoreAll() {
        if (items.isEmpty()) Dialogs.toast(ctx, tr("Tempat Sampah kosong", "The trash is empty")) else restore(items)
    }

    private fun emptyTrash() {
        if (items.isEmpty()) Dialogs.toast(ctx, tr("Tempat Sampah kosong", "The trash is empty")) else deleteForever(items)
    }
}
