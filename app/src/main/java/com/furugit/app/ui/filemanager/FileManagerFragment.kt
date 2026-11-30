package com.furugit.app.ui.filemanager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.L
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtShort
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.Conflict
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.core.storage.FileSort
import com.furugit.app.core.storage.RenameMode
import com.furugit.app.core.storage.StorageAccess
import com.furugit.app.core.storage.TrashBin
import com.furugit.app.data.preferences.FileStore
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.github.releases.Updater
import com.furugit.app.ui.blame.BlameFragment
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.DBtn
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.Fonts
import com.furugit.app.ui.components.FuruIconButton
import com.furugit.app.ui.components.GlassPopup
import com.furugit.app.ui.components.Keyboard
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.PopupItem
import com.furugit.app.ui.components.SortArrowsDrawable
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.dropdown
import com.furugit.app.ui.components.endIcon
import com.furugit.app.ui.components.fileRow
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.onChange
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.components.title
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * File Manager: jelajah folder, salin / potong / tempel / hapus, ganti nama, urutkan, detail, cari, buat folder atau
 * file teks, kompres / ekstrak zip, bagikan, dan buka berkas (teks, gambar, audio, video) lewat pratinjau bawaan.
 * Daftar dibagi 50 item per halaman. Ketuk lama = pilih beberapa item.
 */
class FileManagerFragment : BaseFragment() {
    private val st = FileManagerState
    private val pageSize = 50
    private var dir: File = File("/")
    private var page = 0
    private var query = ""
    private var deep = false
    private var results: List<File>? = null
    private val selected = LinkedHashSet<String>()
    private var shown: List<File> = emptyList()
    private var listBox: LinearLayout? = null
    private var panel = 0

    override fun refresh() {
        content.removeAllViews()
        if (!StorageAccess.hasAccess(ctx)) {
            content.title(tr("Izin akses file dibutuhkan", "File access is required"))
            content.hint(
                tr(
                    "Pengelola File perlu izin Akses semua file untuk menampilkan isi penyimpanan.",
                    "The File Manager needs the All files access permission to show your storage."
                )
            )
            content.button(tr("Izin akses semua file", "All files access")) { StorageAccess.request(requireActivity()) }
            return
        }
        var start = st.dir
        if (start == null || !start.isDirectory) start = RepoStore.active()?.let { File(it.path) }?.takeIf { it.isDirectory }
        if (start == null || !start.isDirectory) start = FileOps.storageRoot()
        dir = start
        st.dir = start

        content.card(onClick = { pickAncestor() }) {
            sectionLabel(tr("Folder saat ini", "Current folder"))
            label(dir.absolutePath, 13f, mono = true)
            hint(tr("Ketuk untuk pindah ke folder induk.", "Tap to jump to a parent folder."))
        }

        // baris ikon: Naik, Penyimpanan, Repo GitHub, Urutkan, Cari
        val iconRow = content.hrow {}
        iconRow.clipChildren = false
        val panelHost = LinearLayout(ctx)
        panelHost.orientation = LinearLayout.VERTICAL
        var sortBtn: FuruIconButton? = null
        var searchBtn: FuruIconButton? = null

        fun showPanel() {
            panelHost.removeAllViews()
            sortBtn?.active = panel == 1
            searchBtn?.active = panel == 2
            (panelHost.layoutParams as? LinearLayout.LayoutParams)?.topMargin = if (panel == 0) 0 else ctx.dp(12)
            panelHost.requestLayout()
            if (panel == 1) buildSortPanel(panelHost)
            if (panel == 2) buildSearchPanel(panelHost)
        }

        fun iconBtn(res: Int, desc: String, onClick: () -> Unit): FuruIconButton {
            val b = FuruIconButton(ctx)
            b.setIconRes(res)
            b.contentDescription = desc
            b.setOnClickListener { onClick() }
            iconRow.addView(b, LinearLayout.LayoutParams(0, ctx.dp(52), 1f).apply { if (iconRow.childCount > 0) marginStart = ctx.dp(10) })
            return b
        }
        iconBtn(R.drawable.ic_up, tr("Naik", "Up")) { goUp() }
        iconBtn(R.drawable.ic_folder, tr("Penyimpanan", "Storage")) { go(FileOps.storageRoot()) }
        iconBtn(R.drawable.ic_github, tr("Repo aktif", "Active repo")) {
            val r = RepoStore.active()
            if (r == null) Dialogs.toast(ctx, tr("Belum ada repository aktif", "No active repository")) else go(File(r.path))
        }
        iconBtn(R.drawable.ic_star, tr("Favorit & terbaru", "Favorites & recent")) { showFavorites() }
        sortBtn = iconBtn(R.drawable.ic_sort, tr("Urutkan", "Sort")) {
            panel = if (panel == 1) 0 else 1
            showPanel()
        }
        searchBtn = iconBtn(R.drawable.ic_search, tr("Cari", "Search")) {
            panel = if (panel == 2) 0 else 2
            showPanel()
        }
        // panel urutkan / cari muncul di bawah ikon, hanya satu yang terbuka
        content.addView(panelHost, LinearLayout.LayoutParams(MATCH, WRAP))
        showPanel()

        content.hrow {
            button(tr("Baru", "New")) { newItem() }
            val clip = if (st.clipZip != null) st.clipZipPaths.size else st.clipPaths.size
            val b = button(
                if (clip == 0) tr("Tempel", "Paste") else tr("Tempel", "Paste") + " (" + clip + (if (st.clipCut) " ✂" else "") + ")",
                true
            ) { paste() }
            if (clip == 0) b.setDimmed(true)
        }

        val lb = content.card { }
        listBox = lb
        renderList()
        content.hrow {
            button(tr("Tempat Sampah", "Trash"), true) {
                (requireActivity() as MainActivity).push(TrashFragment(), tr("Tempat Sampah", "Trash"))
            }
            button(tr("Analisis penyimpanan", "Storage analysis"), true) {
                (requireActivity() as MainActivity).push(StorageAnalyzerFragment.of(dir.absolutePath), tr("Analisis penyimpanan", "Storage analysis"))
            }
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                TrashBin.purgeExpired()
            } catch (e: Exception) {
            }
        }
    }

    private fun buildSortPanel(host: LinearLayout) {
        host.card {
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val names = listOf(tr("Nama", "Name"), tr("Ukuran", "Size"), tr("Tanggal diubah", "Date modified"), tr("Jenis", "Type"))
            val dd = row.dropdown(names, FileSort.values().indexOf(st.sort)) { i ->
                st.sort = FileSort.values()[i]
                page = 0
                renderList()
            }
            (dd.layoutParams as LinearLayout.LayoutParams).apply {
                width = 0
                weight = 1f
                topMargin = 0
            }
            val pal = Pal.of(context)
            val ab = FuruIconButton(context)
            fun arrows() = ab.setIconDrawable(SortArrowsDrawable(pal.accent, pal.muted, st.asc))
            arrows()
            ab.contentDescription = tr("Urutan naik / turun", "Ascending / descending")
            ab.setOnClickListener {
                st.asc = !st.asc
                arrows()
                page = 0
                renderList()
            }
            row.addView(ab, LinearLayout.LayoutParams(context.dp(52), context.dp(52)).apply { marginStart = context.dp(10) })
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            val cb = CheckBox(context)
            cb.text = tr("Tampilkan file titik", "Show dotfiles")
            cb.isChecked = st.showHidden
            cb.setOnCheckedChangeListener { _, on ->
                st.showHidden = on
                page = 0
                renderList()
            }
            addView(cb)
        }
    }

    private fun buildSearchPanel(host: LinearLayout) {
        host.card {
            val cb = CheckBox(context)
            cb.text = tr("Termasuk subfolder", "Include subfolders")
            cb.isChecked = deep
            val et = input(tr("Cari file atau folder", "Search files or folders"), query)
            et.imeOptions = EditorInfo.IME_ACTION_SEARCH
            et.onChange { query = it.trim() }
            val doSearch = {
                query = et.text.toString().trim()
                deep = cb.isChecked
                Keyboard.release(et, content.rootView.findViewById(android.R.id.content))
                runSearch()
            }
            et.setOnEditorActionListener { _, _, _ ->
                doSearch()
                true
            }
            et.endIcon(R.drawable.ic_search) { doSearch() }
            cb.setOnCheckedChangeListener { _, on -> deep = on }
            addView(cb)
        }
    }

    override fun handleBack(): Boolean {
        if (results != null) {
            query = ""
            results = null
            page = 0
            refresh()
            return true
        }
        if (selected.isNotEmpty()) {
            selected.clear()
            renderList()
            return true
        }
        val parent = dir.parentFile
        if (parent != null && dir.absolutePath != FileOps.storageRoot().absolutePath && parent.canRead()) {
            go(parent)
            return true
        }
        return false
    }

    // ───────────── navigasi ─────────────

    private fun go(f: File) {
        FileStore.addRecent(f.absolutePath)
        st.dir = f
        dir = f
        page = 0
        query = ""
        results = null
        selected.clear()
        refresh()
    }

    private fun goUp() {
        val p = dir.parentFile
        if (p == null || !p.canRead()) Dialogs.toast(ctx, tr("Sudah di folder paling atas", "Already at the top folder")) else go(p)
    }

    private fun pickAncestor() {
        val chain = generateSequence(dir) { it.parentFile }.toList()
        Dialogs.choose(ctx, tr("Pindah ke folder", "Go to folder"), chain.map { it.absolutePath }) { go(chain[it]) }
    }

    // ───────────── daftar ─────────────

    private fun iconFor(f: File): Int = when (FileOps.kindOf(f)) {
        FileKind.FOLDER -> R.drawable.ic_folder_open
        FileKind.TEXT -> R.drawable.ic_text
        FileKind.IMAGE -> R.drawable.ic_image
        FileKind.AUDIO -> R.drawable.ic_audio
        FileKind.VIDEO -> R.drawable.ic_video
        FileKind.ZIP -> R.drawable.ic_stash
        else -> R.drawable.ic_file
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        val base = results ?: FileOps.list(dir, st.showHidden)
        val items = FileOps.sorted(base, st.sort, st.asc)
        shown = items
        if (items.isEmpty()) {
            box.hint(if (results != null) tr("Tidak ada hasil pencarian.", "No search results.") else tr("Folder ini kosong.", "This folder is empty."))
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
        headerRow(box, items.size)
        for (f in items.subList(from, to)) addEntry(box, f)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
            (content.parent as? android.widget.ScrollView)?.post { (content.parent as android.widget.ScrollView).smoothScrollTo(0, 0) }
        }
    }

    /** Baris di bawah pagination atas: jumlah item (atau yang dipilih) di kiri, ikon menu pilih dan pilih semua di kanan. */
    private fun headerRow(box: LinearLayout, total: Int) {
        val pal = Pal.of(ctx)
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val tv = TextView(ctx)
        tv.text = (if (results != null) tr("Hasil: ", "Results: ") else "") +
            (if (selected.isEmpty()) "$total item" else selected.size.toString() + " " + tr("dipilih", "selected") + " · $total item")
        tv.textSize = 18f
        tv.typeface = Fonts.semibold(ctx)
        tv.setTextColor(pal.muted)
        row.addView(tv, LinearLayout.LayoutParams(0, WRAP, 1f))
        val menu = FuruIconButton(ctx)
        menu.setIconRes(R.drawable.ic_checklist)
        menu.contentDescription = tr("Menu mode pilih", "Selection menu")
        menu.setOnClickListener { showSelectMenu(menu) }
        row.addView(menu, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46)))
        val all = FuruIconButton(ctx)
        all.setIconRes(R.drawable.ic_grid)
        all.active = total > 0 && selected.size == total
        all.contentDescription = tr("Pilih semua", "Select all")
        all.setOnClickListener { toggleAll() }
        row.addView(all, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46)).apply { marginStart = ctx.dp(8) })
        box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(8) })
    }

    private fun showSelectMenu(anchor: View) {
        GlassPopup.show(
            anchor,
            listOf(
                PopupItem(R.drawable.ic_copy, tr("Salin", "Copy")) { needSelection { toClip(false) } },
                PopupItem(R.drawable.ic_cut, tr("Potong", "Cut")) { needSelection { toClip(true) } },
                PopupItem(R.drawable.ic_delete, tr("Hapus", "Delete")) { needSelection { confirmDelete() } },
                PopupItem(R.drawable.ic_close, tr("Batal pilih", "Unselect")) {
                    selected.clear()
                    renderList()
                },
                PopupItem(R.drawable.ic_layers, tr("Lainnya", "More")) { needSelection { moreActions() } }
            )
        )
    }

    private fun needSelection(block: () -> Unit) {
        if (selected.isEmpty()) Dialogs.toast(ctx, tr("Belum ada item dipilih", "No items selected")) else block()
    }

    private fun toggleAll() {
        if (shown.isNotEmpty() && selected.size == shown.size) selected.clear() else for (f in shown) selected.add(f.absolutePath)
        renderList()
    }

    private fun addEntry(box: LinearLayout, f: File) {
        val isSel = f.absolutePath in selected
        val meta = if (f.isDirectory) (f.list()?.size ?: 0).toString() + " item" else fmtBytes(f.length())
        var sub = meta
        if (results != null) {
            val rel = (f.parent ?: "").removePrefix(dir.absolutePath).trimStart('/')
            if (rel.isNotEmpty()) sub += " · $rel"
        }
        box.fileRow(
            iconFor(f), f.name, sub, fmtShort(f.lastModified()), isSel,
            onClick = { if (selected.isNotEmpty()) toggle(f) else open(f) },
            onLong = { toggle(f) },
            onCheck = { toggle(f) }
        )
    }

    private fun toggle(f: File) {
        val p = f.absolutePath
        if (!selected.remove(p)) selected.add(p)
        renderList()
    }

    private fun selFiles(): List<File> = selected.map { File(it) }

    // ───────────── membuka berkas ─────────────

    private fun push(f: androidx.fragment.app.Fragment, title: String) {
        (requireActivity() as MainActivity).push(f, title)
    }

    private fun open(f: File) {
        if (!f.isDirectory) FileStore.addRecent(f.absolutePath)
        when (FileOps.kindOf(f)) {
            FileKind.FOLDER -> go(f)
            FileKind.TEXT -> push(TextEditorFragment.of(f.absolutePath), f.name)
            FileKind.IMAGE, FileKind.AUDIO, FileKind.VIDEO -> push(MediaPreviewFragment.of(f.absolutePath), f.name)
            FileKind.ZIP -> push(ZipBrowserFragment.of(f.absolutePath), f.name)
            FileKind.APK -> actionsFor(
                f,
                listOf(
                    Pair(tr("Pasang APK", "Install APK"), { Updater.install(ctx, f) }),
                    Pair(tr("Detail", "Details"), { details(listOf(f)) })
                )
            )
            else -> actionsFor(
                f,
                listOf(
                    Pair(tr("Buka sebagai teks", "Open as text"), { push(TextEditorFragment.of(f.absolutePath), f.name) }),
                    Pair(tr("Buka dengan aplikasi lain", "Open with another app"), { FileIntents.open(ctx, f) }),
                    Pair(tr("Detail", "Details"), { details(listOf(f)) })
                )
            )
        }
    }

    private fun actionsFor(f: File, acts: List<Pair<String, () -> Unit>>) {
        Dialogs.choose(ctx, f.name, acts.map { it.first }) { acts[it].second() }
    }

    // ───────────── pekerjaan latar ─────────────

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

    private fun changed() {
        (activity as? MainActivity)?.markOthersDirty(this)
    }

    // ───────────── pencarian ─────────────

    private fun runSearch() {
        if (query.isEmpty()) {
            results = null
            page = 0
            renderList()
            return
        }
        val q = query
        val rec = deep
        work({ FileOps.search(dir, q, rec, st.showHidden) }) { res ->
            results = res
            page = 0
            renderList()
            if (res.size >= 500) Dialogs.toast(ctx, tr("Hanya 500 hasil pertama yang ditampilkan.", "Only the first 500 results are shown."))
        }
    }

    // ───────────── buat baru ─────────────

    private fun newItem() {
        Dialogs.choose(ctx, tr("Buat baru", "Create new"), listOf(tr("Folder baru", "New folder"), tr("File teks baru", "New text file"))) { i ->
            if (i == 0) {
                Dialogs.prompt(ctx, tr("Folder baru", "New folder"), tr("Nama folder", "Folder name")) { name ->
                    if (name.isNotEmpty()) work({ FileOps.createFolder(dir, name) }) {
                        changed()
                        refresh()
                    }
                }
            } else {
                Dialogs.prompt(ctx, tr("File teks baru", "New text file"), tr("Nama file", "File name"), "catatan.txt") { name ->
                    if (name.isNotEmpty()) work({ FileOps.createTextFile(dir, name) }) { f ->
                        changed()
                        refresh()
                        push(TextEditorFragment.of(f.absolutePath), f.name)
                    }
                }
            }
        }
    }

    // ───────────── salin / potong / tempel ─────────────

    private fun toClip(cut: Boolean) {
        st.clipZip = null
        st.clipZipPaths = emptyList()
        st.clipPaths = selected.toList()
        st.clipCut = cut
        selected.clear()
        Dialogs.toast(ctx, (if (cut) tr("Dipotong: ", "Cut: ") else tr("Disalin: ", "Copied: ")) + st.clipPaths.size + " item")
        refresh()
    }

    private fun pasteFromZip() {
        val zip = File(st.clipZip ?: return)
        val paths = st.clipZipPaths
        val conflict = paths.any { File(dir, it.trimEnd('/').substringAfterLast('/')).exists() }
        val doExtract = { policy: Conflict ->
            val cut = st.clipCut
            val target = dir
            work({
                val n = FileOps.archiveExtract(zip, paths, target, policy)
                if (cut) FileOps.zipRemove(zip, paths)
                n
            }) { n ->
                if (cut) {
                    st.clipZip = null
                    st.clipZipPaths = emptyList()
                }
                changed()
                Dialogs.toast(ctx, n.toString() + tr(" berkas diekstrak", " files extracted"))
                refresh()
            }
        }
        if (!conflict) {
            doExtract(Conflict.RENAME)
        } else {
            Dialogs.choose(
                ctx, tr("Sebagian sudah ada di folder ini", "Some already exist in this folder"),
                listOf(tr("Simpan keduanya (ganti nama)", "Keep both (rename)"), tr("Timpa", "Overwrite"), tr("Lewati", "Skip"))
            ) { i -> doExtract(Conflict.values()[i]) }
        }
    }

    private fun paste() {
        if (st.clipZip != null) {
            pasteFromZip()
            return
        }
        if (st.clipPaths.isEmpty()) {
            Dialogs.toast(ctx, tr("Papan klip kosong", "Clipboard is empty"))
            return
        }
        val sources = st.clipPaths.map { File(it) }
        val conflict = sources.any { File(dir, it.name).exists() }
        if (!conflict) {
            doPaste(sources, Conflict.RENAME)
            return
        }
        Dialogs.choose(
            ctx, tr("Sebagian sudah ada di folder ini", "Some already exist in this folder"),
            listOf(tr("Simpan keduanya (ganti nama)", "Keep both (rename)"), tr("Timpa", "Overwrite"), tr("Lewati", "Skip"))
        ) { i -> doPaste(sources, Conflict.values()[i]) }
    }

    private fun doPaste(sources: List<File>, policy: Conflict) {
        val cut = st.clipCut
        val target = dir
        work({ FileOps.paste(sources, target, cut, policy) }) { r ->
            if (cut && r.done > 0) st.clipPaths = emptyList()
            changed()
            val msg = tr("Selesai: ", "Done: ") + r.done + tr(" diproses, ", " processed, ") + r.skipped + tr(" dilewati, ", " skipped, ") + r.failed.size + tr(" gagal.", " failed.")
            val extra = if (r.failed.isEmpty()) "" else "\n\n" + r.failed.joinToString("\n") { "• $it" }
            Dialogs.result(ctx, r.failed.isEmpty(), msg + extra)
            refresh()
        }
    }

    // ───────────── hapus ─────────────

    /** Hapus permanen (tanpa Tempat Sampah). */
    private fun confirmDeleteForever() {
        val files = selFiles()
        val repo = RepoStore.active()?.let { File(it.path).canonicalPath }
        var danger = false
        if (repo != null) {
            for (f in files) {
                val c = f.canonicalPath
                if (c == repo || repo.startsWith(c + "/") || c == "$repo/.git" || c.startsWith("$repo/.git/")) danger = true
            }
        }
        val names = files.take(5).joinToString("\n") { "• " + it.name } + (if (files.size > 5) "\n…" else "")
        val warn = if (danger) "\n\n⚠ " + tr("Ini mencakup folder repository aktif atau folder .git; menghapusnya menghilangkan riwayat Git.", "This includes the active repository folder or its .git folder; deleting it erases the Git history.") else ""
        Dialogs.confirm(
            ctx, tr("Hapus ", "Delete ") + files.size + " item?",
            names + "\n\n" + tr("Tidak bisa dikembalikan.", "This cannot be undone.") + warn,
            tr("Hapus", "Delete")
        ) {
            work({
                var fail = 0
                for (f in files) if (!FileOps.delete(f)) fail++
                fail
            }) { fail ->
                selected.clear()
                changed()
                if (fail > 0) Dialogs.result(ctx, false, fail.toString() + tr(" item gagal dihapus.", " items could not be deleted."))
                refresh()
            }
        }
    }

    /** Hapus biasa: item dipindah ke Tempat Sampah dan bisa dipulihkan selama ${TrashBin.DAYS} hari. */
    private fun confirmDelete() {
        val files = selFiles()
        val repo = RepoStore.active()?.let { File(it.path).canonicalPath }
        var danger = false
        if (repo != null) {
            for (f in files) {
                val c = f.canonicalPath
                if (c == repo || repo.startsWith(c + "/") || c == "$repo/.git" || c.startsWith("$repo/.git/")) danger = true
            }
        }
        val names = files.take(5).joinToString("\n") { "• " + it.name } + (if (files.size > 5) "\n…" else "")
        val warn = if (danger) "\n\n⚠ " + tr("Ini mencakup folder repository aktif atau folder .git.", "This includes the active repository folder or its .git folder.") else ""
        Dialogs.confirm(
            ctx, tr("Pindahkan ", "Move ") + files.size + tr(" item ke Tempat Sampah?", " items to the Trash?"),
            names + "\n\n" + tr("Bisa dipulihkan dari Tempat Sampah selama ${TrashBin.DAYS} hari.", "Can be restored from the Trash for ${TrashBin.DAYS} days.") + warn,
            tr("Pindahkan", "Move")
        ) {
            work({
                var fail = 0
                for (f in files) {
                    try {
                        TrashBin.moveToTrash(f)
                    } catch (e: Exception) {
                        fail++
                    }
                }
                fail
            }) { fail ->
                selected.clear()
                changed()
                if (fail > 0) Dialogs.result(ctx, false, fail.toString() + tr(" item gagal dipindahkan.", " items could not be moved."))
                refresh()
            }
        }
    }

    // ───────────── aksi lainnya ─────────────

    private fun moreActions() {
        val files = selFiles()
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        if (files.size == 1) {
            val f = files[0]
            add(tr("Ganti nama", "Rename")) { rename(f) }
            add(tr("Detail", "Details")) { details(files) }
            add(tr("Salin path", "Copy path")) { copyPath(f) }
            if (f.isFile) {
                add(tr("Bagikan", "Share")) { FileIntents.share(ctx, f) }
                add(tr("Buka dengan aplikasi lain", "Open with another app")) { FileIntents.open(ctx, f) }
            }
            if (FileOps.kindOf(f) == FileKind.ZIP) add(tr("Ekstrak di sini", "Extract here")) { extract(f) }
            val rel = if (f.isFile) BlameFragment.relPath(f) else null
            if (rel != null) add(tr("Blame (siapa mengubah baris)", "Blame (who changed each line)")) { push(BlameFragment.of(rel), "Blame") }
        } else {
            add(tr("Detail", "Details")) { details(files) }
        }
        if (files.size >= 2) add(tr("Ganti nama massal", "Bulk rename")) { bulkRename(files) }
        add(tr("Kompres ke ZIP", "Compress to ZIP")) { compress(files) }
        add(tr("Hapus permanen (tanpa sampah)", "Delete forever (skip the trash)")) { confirmDeleteForever() }
        add(tr("Pilih semua di folder ini", "Select all in this folder")) {
            for (f in shown) selected.add(f.absolutePath)
            renderList()
        }
        Dialogs.choose(ctx, selected.size.toString() + " " + tr("dipilih", "selected"), acts.map { it.first }) { acts[it].second() }
    }

    /** Favorit dan terbaru: tambah / buang folder ini dari favorit, lalu daftar favorit dan item terbaru. */
    private fun showFavorites() {
        val favs = FileStore.favorites().filter { File(it).exists() }
        val recents = FileStore.recents().filter { File(it).exists() }
        val labels = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        val here = dir.absolutePath
        labels.add(if (FileStore.isFavorite(here)) "★  " + tr("Hapus folder ini dari favorit", "Remove this folder from favorites") else "☆  " + tr("Tambah folder ini ke favorit", "Add this folder to favorites"))
        acts.add {
            val added = FileStore.toggleFavorite(here)
            Dialogs.toast(ctx, if (added) tr("Ditambahkan ke favorit", "Added to favorites") else tr("Dibuang dari favorit", "Removed from favorites"))
        }
        fun entry(prefix: String, p: String) {
            val f = File(p)
            labels.add(prefix + "  " + f.name.ifEmpty { p } + "  —  " + (f.parent ?: ""))
            acts.add { if (f.isDirectory) go(f) else open(f) }
        }
        for (p in favs) entry("★", p)
        for (p in recents) entry("↺", p)
        if (recents.isNotEmpty()) {
            labels.add("✕  " + tr("Hapus daftar terbaru", "Clear the recent list"))
            acts.add {
                FileStore.clearRecents()
                Dialogs.toast(ctx, tr("Daftar terbaru dihapus", "Recent list cleared"))
            }
        }
        Dialogs.choose(ctx, tr("Favorit & terbaru", "Favorites & recent"), labels) { acts[it]() }
    }

    /** Ganti nama beberapa item sekaligus: pilih cara, isi teks, lihat pratinjau, lalu terapkan. */
    private fun bulkRename(files: List<File>) {
        val modes = RenameMode.values()
        val names = listOf(
            tr("Cari dan ganti teks", "Find and replace text"), tr("Tambah awalan", "Add a prefix"), tr("Tambah akhiran (sebelum ekstensi)", "Add a suffix (before the extension)"),
            tr("Penomoran urut", "Sequential numbering"), tr("Huruf kecil semua", "All lowercase"), tr("HURUF BESAR semua", "ALL UPPERCASE")
        )
        var sel = 0
        var etA: EditText? = null
        var etB: EditText? = null
        Dialogs.form(ctx, tr("Ganti nama massal", "Bulk rename") + " (" + files.size + ")", tr("Pratinjau", "Preview"), { box ->
            box.dropdown(names, sel) { sel = it }
            etA = box.input(tr("Teks / awalan / akhiran / templat", "Text / prefix / suffix / template"))
            etB = box.input(tr("Pengganti, atau nomor awal untuk penomoran", "Replacement, or the first number for numbering"))
            box.hint(
                tr(
                    "Penomoran: templat memakai {n} (nomor), {name} (nama asli), {ext}; mis. Foto_{n}. Kosong = {name}_{n}.",
                    "Numbering: the template uses {n} (number), {name} (original name), {ext}; e.g. Photo_{n}. Empty = {name}_{n}."
                )
            )
        }) {
            val a = etA?.text?.toString().orEmpty()
            val b = etB?.text?.toString().orEmpty()
            val plan = FileOps.renamePlan(files, modes[sel], a, b)
            val count = plan.count { it.first.name != it.second }
            if (count == 0) {
                Dialogs.toast(ctx, tr("Tidak ada nama yang berubah", "No name would change"))
            } else {
                val preview = plan.filter { it.first.name != it.second }.take(8).joinToString("\n") { it.first.name + "  →  " + it.second } + (if (count > 8) "\n…" else "")
                Dialogs.confirm(ctx, tr("Ganti nama $count item?", "Rename $count items?"), preview, tr("Ganti nama", "Rename")) {
                    work({ FileOps.applyRename(plan) }) {
                        selected.clear()
                        changed()
                        refresh()
                    }
                }
            }
        }
    }

    private fun copyPath(f: File) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("path", f.absolutePath))
        Dialogs.toast(ctx, tr("Path disalin.", "Path copied."))
    }

    private fun rename(f: File) {
        Dialogs.prompt(ctx, tr("Ganti nama", "Rename"), tr("Nama baru", "New name"), f.name) { name ->
            if (name.isNotEmpty() && name != f.name) work({ FileOps.rename(f, name) }) {
                selected.clear()
                changed()
                refresh()
            }
        }
    }

    private fun compress(files: List<File>) {
        val def = (if (files.size == 1) files[0].name else tr("arsip", "archive")) + ".zip"
        Dialogs.prompt(ctx, tr("Kompres ke ZIP", "Compress to ZIP"), tr("Nama file zip", "Zip file name"), def) { name ->
            if (name.isNotEmpty()) {
                val zipName = if (name.endsWith(".zip", true)) name else "$name.zip"
                val target = dir
                work({
                    if (!FileOps.validName(zipName)) throw com.furugit.app.core.common.GitUserError("Nama tidak valid.")
                    val out = FileOps.uniqueFile(target, zipName)
                    FileOps.zip(files, out)
                    out
                }) { out ->
                    selected.clear()
                    changed()
                    Dialogs.toast(ctx, tr("Dibuat: ", "Created: ") + out.name)
                    refresh()
                }
            }
        }
    }

    private fun extract(zip: File) {
        val target = dir
        work({
            val out = FileOps.uniqueFile(target, zip.nameWithoutExtension)
            FileOps.extractAll(zip, out)
            out
        }) { out ->
            selected.clear()
            changed()
            Dialogs.toast(ctx, tr("Diekstrak ke ", "Extracted to ") + out.name)
            refresh()
        }
    }

    private fun details(files: List<File>) {
        work({
            var n = 0
            var folders = 0
            var bytes = 0L
            for (f in files) {
                val s = FileOps.stats(f)
                n += s.files
                folders += s.folders
                bytes += s.bytes
            }
            Triple(n, folders, bytes)
        }) { (n, folders, bytes) ->
            val sb = StringBuilder()
            if (files.size == 1) {
                val f = files[0]
                sb.append(tr("Nama: ", "Name: ")).append(f.name).append("\n")
                sb.append(tr("Lokasi: ", "Location: ")).append(f.parent ?: "/").append("\n")
                sb.append(tr("Jenis: ", "Type: ")).append(if (f.isDirectory) tr("Folder", "Folder") else FileOps.mime(f)).append("\n")
                sb.append(tr("Ukuran: ", "Size: ")).append(fmtBytes(bytes)).append(" (").append(bytes).append(" B)").append("\n")
                if (f.isDirectory) sb.append(tr("Isi: ", "Contents: ")).append(n).append(tr(" file, ", " files, ")).append(folders).append(tr(" folder", " folders")).append("\n")
                sb.append(tr("Diubah: ", "Modified: ")).append(fmtTime(f.lastModified())).append("\n")
                sb.append(tr("Izin: ", "Access: ")).append(if (f.canRead()) tr("baca", "read") else "-").append(if (f.canWrite()) ", " + tr("tulis", "write") else "")
                if (f.isFile) {
                    Dialogs.show(
                        ctx, tr("Detail", "Details"), sb.toString(), null,
                        listOf(
                            DBtn(tr("Tutup", "Close")),
                            DBtn("SHA-256", primary = true, keepOpen = true) { work({ FileOps.sha256(f) }) { h -> Dialogs.info(ctx, "SHA-256", h) } }
                        )
                    )
                    return@work
                }
            } else {
                sb.append(files.size).append(" item").append("\n")
                sb.append(tr("Total ukuran: ", "Total size: ")).append(fmtBytes(bytes)).append("\n")
                sb.append(tr("Isi: ", "Contents: ")).append(n).append(tr(" file, ", " files, ")).append(folders).append(tr(" folder", " folders"))
            }
            Dialogs.info(ctx, tr("Detail", "Details"), sb.toString())
        }
    }
}
