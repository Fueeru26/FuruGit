package com.furugit.app.ui.repobrowser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import com.furugit.app.core.common.L
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.core.storage.FileSort
import com.furugit.app.data.preferences.Prefs
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.contents.ContentItem
import com.furugit.app.github.contents.ContentsApi
import com.furugit.app.github.contents.TreeResult
import com.furugit.app.ui.actions.DownloadUi
import com.furugit.app.ui.components.BaseFragment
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
import com.furugit.app.ui.components.openLink
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.filemanager.MediaPreviewFragment
import com.furugit.app.ui.filemanager.TextEditorFragment
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Penjelajah Repo: menjelajah isi repository di GitHub (bukan salinan di HP) pada branch atau tag tertentu.
 * Hanya fitur yang didukung GitHub: jelajah, ganti branch / tag, urutkan, cari (juga di subfolder), detail, riwayat,
 * pratinjau teks / gambar / audio / video, edit file dan hapus file (masing-masing satu commit), file baru (commit),
 * unduh file atau ZIP repo, serta buka / salin / bagikan tautan. GitHub tidak punya salin, potong, atau tempel.
 */
class RepoBrowserFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private val pageSize = 50
    private var loadedPath = ""
    private var gh: GhRepo? = null
    private var ref = ""
    private var isTag = false
    private var dirPath = ""
    private var items: List<ContentItem> = emptyList()
    private var results: List<ContentItem>? = null
    private var sort = FileSort.NAME
    private var asc = true
    private var showHidden = true
    private var panel = 0
    private var query = ""
    private var deep = false
    private var page = 0
    private var treeCache: Pair<String, TreeResult>? = null
    private val selected = LinkedHashSet<String>()
    private var shownItems: List<ContentItem> = emptyList()
    private var listBox: LinearLayout? = null
    private var hdrRepo: TextView? = null
    private var hdrRef: TextView? = null
    private var hdrPath: TextView? = null
    private val feature get() = tr("Penjelajah Repo", "Repo Browser")

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        if (loadedPath != r.path) {
            loadedPath = r.path
            gh = null
            ref = ""
            isTag = false
            dirPath = ""
            items = emptyList()
            results = null
            query = ""
            page = 0
            panel = 0
            treeCache = null
        }
        content.card(onClick = { pickAncestor() }) {
            sectionLabel(tr("Repository di GitHub", "Repository on GitHub"))
            hdrRepo = label(r.name, 15f, bold = true)
            hdrRef = label("", 13f, mono = true)
            hdrPath = label("/", 13f, mono = true)
            hint(tr("Ketuk untuk pindah ke folder induk.", "Tap to jump to a parent folder."))
        }
        updateHeader()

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
        iconBtn(R.drawable.ic_branch, tr("Branch / tag", "Branch / tag")) { pickRef() }
        iconBtn(R.drawable.ic_github, tr("Buka di GitHub", "Open on GitHub")) { openWeb(webDir()) }
        sortBtn = iconBtn(R.drawable.ic_sort, tr("Urutkan", "Sort")) {
            panel = if (panel == 1) 0 else 1
            showPanel()
        }
        searchBtn = iconBtn(R.drawable.ic_search, tr("Cari", "Search")) {
            panel = if (panel == 2) 0 else 2
            showPanel()
        }
        content.addView(panelHost, LinearLayout.LayoutParams(MATCH, WRAP))
        showPanel()

        content.hrow {
            button(tr("File baru", "New file")) { newFile() }
            button(tr("Unduh ZIP repo", "Download repo ZIP"), true) { downloadZip() }
        }
        listBox = content.card { }
        load()
    }

    private fun updateHeader() {
        val g = gh
        if (g != null) hdrRepo?.text = g.owner + "/" + g.repo
        hdrRef?.text = if (ref.isEmpty()) "…" else (if (isTag) "tag: " else "branch: ") + ref
        hdrPath?.text = "/" + dirPath
    }

    override fun handleBack(): Boolean {
        if (selected.isNotEmpty()) {
            selected.clear()
            renderList()
            return true
        }
        if (results != null) {
            query = ""
            results = null
            page = 0
            refresh()
            return true
        }
        if (dirPath.isNotEmpty()) {
            goDir(dirPath.substringBeforeLast('/', ""))
            return true
        }
        return false
    }

    // ───────────── pekerjaan latar ─────────────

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

    private fun load() {
        val r = RepoStore.active() ?: return
        val act = requireActivity() as MainActivity
        val box = listBox ?: return
        box.removeAllViews()
        box.hint(tr("Memuat isi repository…", "Loading the repository…"))
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                var g = gh
                if (g == null) {
                    g = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Contents")
                    gh = g
                }
                if (ref.isEmpty()) ref = ContentsApi.defaultBranch(g)
                val list = ContentsApi.list(g, ref, dirPath)
                if (view == null) return@launch
                items = list
                updateHeader()
                renderList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    box.removeAllViews()
                    box.hint(e.friendly())
                    box.button(tr("Coba lagi", "Retry")) { refresh() }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    // ───────────── navigasi ─────────────

    private fun goDir(path: String) {
        selected.clear()
        dirPath = path
        results = null
        query = ""
        page = 0
        refresh()
    }

    private fun goUp() {
        if (dirPath.isEmpty()) Dialogs.toast(ctx, tr("Sudah di folder paling atas", "Already at the top folder")) else goDir(dirPath.substringBeforeLast('/', ""))
    }

    private fun pickAncestor() {
        val chain = ArrayList<String>()
        var p = dirPath
        while (true) {
            chain.add(p)
            if (p.isEmpty()) break
            p = p.substringBeforeLast('/', "")
        }
        Dialogs.choose(ctx, tr("Pindah ke folder", "Go to folder"), chain.map { "/" + it }) { goDir(chain[it]) }
    }

    private fun pickRef() {
        val g = gh
        if (g == null) {
            Dialogs.toast(ctx, tr("Tunggu sampai isi repository termuat.", "Wait until the repository has loaded."))
            return
        }
        work({ ContentsApi.refs(g) }) { refs ->
            val labels = ArrayList<String>()
            val picks = ArrayList<Pair<String, Boolean>>()
            for (b in refs.branches) {
                labels.add("branch · $b")
                picks.add(Pair(b, false))
            }
            for (t in refs.tags) {
                labels.add("tag · $t")
                picks.add(Pair(t, true))
            }
            Dialogs.choose(ctx, tr("Pilih branch atau tag", "Pick a branch or tag"), labels) { i ->
                ref = picks[i].first
                isTag = picks[i].second
                treeCache = null
                goDir("")
            }
        }
    }

    // ───────────── daftar ─────────────

    private fun sorted(list: List<ContentItem>): List<ContentItem> {
        val cmp: Comparator<ContentItem> = when (sort) {
            FileSort.SIZE -> compareBy<ContentItem> { it.size }.thenBy { it.name.lowercase() }
            FileSort.TYPE -> compareBy<ContentItem> { it.name.substringAfterLast('.', "").lowercase() }.thenBy { it.name.lowercase() }
            else -> compareBy<ContentItem> { it.name.lowercase() }
        }
        val c = if (asc) cmp else cmp.reversed()
        return list.filter { it.isDir }.sortedWith(c) + list.filter { !it.isDir }.sortedWith(c)
    }

    private fun iconFor(i: ContentItem): Int {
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
        var base = results ?: items
        if (!showHidden) base = base.filter { !it.name.startsWith(".") }
        val list = sorted(base)
        if (list.isEmpty()) {
            box.hint(if (results != null) tr("Tidak ada hasil pencarian.", "No search results.") else tr("Folder ini kosong.", "This folder is empty."))
            return
        }
        val pages = maxOf(1, (list.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(list.size, from + pageSize)
        shownItems = list
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
        }
        headerRow(box, list.size)
        for (i in list.subList(from, to)) {
            var sub = if (i.isDir) tr("Folder", "Folder") else if (i.type == "submodule") "Submodule" else fmtBytes(i.size)
            if (results != null) sub += " · " + i.path
            box.fileRow(
                iconFor(i), i.name, sub, "", i.path in selected,
                onClick = { if (selected.isNotEmpty()) toggle(i) else tap(i) },
                onLong = { itemActions(i) },
                onCheck = { toggle(i) }
            )
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderList()
            (content.parent as? android.widget.ScrollView)?.post { (content.parent as android.widget.ScrollView).smoothScrollTo(0, 0) }
        }
    }

    private fun toggle(i: ContentItem) {
        if (!selected.remove(i.path)) selected.add(i.path)
        renderList()
    }

    private fun toggleAll() {
        if (shownItems.isNotEmpty() && selected.size == shownItems.size) selected.clear() else for (i in shownItems) selected.add(i.path)
        renderList()
    }

    private fun chosen(): List<ContentItem> = shownItems.filter { it.path in selected }

    private fun needSelection(block: (List<ContentItem>) -> Unit) {
        val c = chosen()
        if (c.isEmpty()) Dialogs.toast(ctx, tr("Belum ada item dipilih", "No items selected")) else block(c)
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
                PopupItem(R.drawable.ic_download, tr("Unduh", "Download")) { needSelection { downloadMany(it) } },
                PopupItem(R.drawable.ic_delete, tr("Hapus (commit)", "Delete (commit)")) { needSelection { deleteMany(it) } },
                PopupItem(R.drawable.ic_copy, tr("Salin tautan", "Copy links")) {
                    needSelection { list ->
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("url", list.joinToString("\n") { webUrl(it) }))
                        Dialogs.toast(ctx, tr("Tautan disalin.", "Links copied."))
                    }
                },
                PopupItem(R.drawable.ic_close, tr("Batal pilih", "Unselect")) {
                    selected.clear()
                    renderList()
                }
            )
        )
    }

    private fun downloadMany(list: List<ContentItem>) {
        val g = gh ?: return
        val dir = Prefs.downloadDir
        if (dir.isBlank()) {
            DownloadUi.noFolder(ctx)
            return
        }
        val files = list.filter { !it.isDir }
        if (files.isEmpty()) {
            Dialogs.toast(ctx, tr("Folder tidak bisa diunduh satuan; pakai Unduh ZIP repo.", "Folders cannot be downloaded one by one; use Download repo ZIP."))
            return
        }
        val refNow = ref
        work({
            for (i in files) ContentsApi.downloadFile(g, refNow, i.path, FileOps.uniqueFile(File(dir), i.name))
            files.size
        }) { n ->
            selected.clear()
            Dialogs.result(ctx, true, n.toString() + tr(" file tersimpan di ", " files saved to ") + dir)
            renderList()
        }
    }

    private fun deleteMany(list: List<ContentItem>) {
        val g = gh ?: return
        if (isTag) {
            Dialogs.info(ctx, tr("Hapus", "Delete"), tr("Tag tidak bisa diubah. Pilih sebuah branch dulu.", "Tags cannot be changed. Pick a branch first."))
            return
        }
        val files = list.filter { !it.isDir }
        if (files.isEmpty()) {
            Dialogs.toast(ctx, tr("Folder tidak bisa dihapus lewat GitHub API.", "Folders cannot be deleted through the GitHub API."))
            return
        }
        val refNow = ref
        Dialogs.confirm(
            ctx, tr("Hapus ", "Delete ") + files.size + tr(" file?", " files?"),
            tr("Tiap file dihapus dengan satu commit sendiri di branch ", "Each file is deleted with its own commit on branch ") + refNow + ".", tr("Hapus", "Delete")
        ) {
            work({
                for (i in files) ContentsApi.deleteFile(g, refNow, i.path, i.sha, "Delete " + i.name)
            }) {
                selected.clear()
                load()
            }
        }
    }

    private fun buildSortPanel(host: LinearLayout) {
        host.card {
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val keys = listOf(FileSort.NAME, FileSort.SIZE, FileSort.TYPE)
            val names = listOf(tr("Nama", "Name"), tr("Ukuran", "Size"), tr("Jenis", "Type"))
            val dd = row.dropdown(names, keys.indexOf(sort).coerceAtLeast(0)) { i ->
                sort = keys[i]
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
            fun arrows() = ab.setIconDrawable(SortArrowsDrawable(pal.accent, pal.muted, asc))
            arrows()
            ab.contentDescription = tr("Urutan naik / turun", "Ascending / descending")
            ab.setOnClickListener {
                asc = !asc
                arrows()
                page = 0
                renderList()
            }
            row.addView(ab, LinearLayout.LayoutParams(context.dp(52), context.dp(52)).apply { marginStart = context.dp(10) })
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            val cb = CheckBox(context)
            cb.text = tr("Tampilkan file titik", "Show dotfiles")
            cb.isChecked = showHidden
            cb.setOnCheckedChangeListener { _, on ->
                showHidden = on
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

    private fun runSearch() {
        if (query.isEmpty()) {
            results = null
            page = 0
            renderList()
            return
        }
        val q = query.lowercase()
        if (!deep) {
            results = items.filter { it.name.lowercase().contains(q) }
            page = 0
            renderList()
            return
        }
        val g = gh ?: return
        val cached = treeCache?.takeIf { it.first == ref }?.second
        work({ cached ?: ContentsApi.tree(g, ref) }) { found ->
            treeCache = Pair(ref, found)
            val prefix = if (dirPath.isEmpty()) "" else "$dirPath/"
            results = found.items.filter { it.path.startsWith(prefix) && it.name.lowercase().contains(q) }.take(500)
            page = 0
            renderList()
            if (found.truncated) Dialogs.toast(ctx, tr("Repo sangat besar; hasil mungkin tidak lengkap.", "The repo is very large; results may be incomplete."))
        }
    }

    // ───────────── membuka item ─────────────

    private fun push(f: Fragment, title: String) {
        (requireActivity() as MainActivity).push(f, title)
    }

    private fun tap(i: ContentItem) {
        if (i.isDir) {
            goDir(i.path)
            return
        }
        when (FileOps.kindOf(File(i.name))) {
            FileKind.TEXT -> openText(i, false)
            FileKind.IMAGE, FileKind.AUDIO, FileKind.VIDEO -> openMedia(i)
            else -> itemActions(i)
        }
    }

    private fun cacheFile(g: GhRepo, i: ContentItem): File =
        File(ctx.cacheDir, "repobrowser/" + g.owner + "_" + g.repo + "/" + ref.replace('/', '_') + "/" + i.path)

    private fun openText(i: ContentItem, edit: Boolean) {
        val g = gh ?: return
        if (i.size > FileOps.MAX_TEXT) {
            Dialogs.toast(ctx, tr("Berkas terlalu besar untuk pratinjau teks (maksimal 10 MB).", "The file is too large for a text preview (10 MB max)."))
            return
        }
        val f = cacheFile(g, i)
        val refNow = ref
        work({ ContentsApi.downloadFile(g, refNow, i.path, f) }) {
            if (!edit) {
                push(TextEditorFragment.of(f.absolutePath, true), i.name)
            } else {
                var sha = i.sha
                val hook: (File) -> Unit = { saved ->
                    Dialogs.prompt(ctx, tr("Pesan commit", "Commit message"), tr("Pesan commit", "Commit message"), "Update " + i.name) { msg ->
                        if (msg.isNotEmpty()) {
                            work({
                                val bytes = withContext(Dispatchers.IO) { saved.readBytes() }
                                ContentsApi.putFile(g, refNow, i.path, msg, bytes, sha)
                            }) { newSha ->
                                if (newSha.isNotEmpty()) sha = newSha
                                Dialogs.toast(ctx, tr("Commit terkirim ke ", "Commit pushed to ") + refNow)
                            }
                        }
                    }
                }
                push(TextEditorFragment.of(f.absolutePath, false, hook), i.name)
            }
        }
    }

    private fun openMedia(i: ContentItem) {
        val g = gh ?: return
        if (i.size > 100L * 1024 * 1024) {
            Dialogs.toast(ctx, tr("Berkas lebih dari 100 MB tidak bisa dipratinjau dari GitHub.", "Files over 100 MB cannot be previewed from GitHub."))
            return
        }
        val f = cacheFile(g, i)
        val refNow = ref
        work({ ContentsApi.downloadFile(g, refNow, i.path, f) }) { push(MediaPreviewFragment.of(f.absolutePath), i.name) }
    }

    // ───────────── aksi per item ─────────────

    private fun webDir(): String {
        val g = gh ?: return "https://github.com"
        return "https://github.com/" + g.owner + "/" + g.repo + (if (ref.isEmpty()) "" else "/tree/" + ref + (if (dirPath.isEmpty()) "" else "/$dirPath"))
    }

    private fun webUrl(i: ContentItem): String {
        if (i.htmlUrl.isNotBlank()) return i.htmlUrl
        val g = gh ?: return "https://github.com"
        return "https://github.com/" + g.owner + "/" + g.repo + "/" + (if (i.isDir) "tree/" else "blob/") + ref + "/" + i.path
    }

    private fun openWeb(url: String) {
        ctx.openLink(url)
    }

    private fun itemActions(i: ContentItem) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        add(tr("Detail", "Details")) { detail(i) }
        add(tr("Riwayat commit", "Commit history")) { history(i) }
        if (!i.isDir) {
            if (FileOps.kindOf(File(i.name)) == FileKind.TEXT && !isTag) add(tr("Edit dan commit", "Edit and commit")) { openText(i, true) }
            if (!isTag) add(tr("Hapus (commit)", "Delete (commit)")) { deleteItem(i) }
            add(tr("Unduh ke Folder Output", "Download to the Output Folder")) { downloadItem(i) }
        }
        add(tr("Buka di GitHub", "Open on GitHub")) { openWeb(webUrl(i)) }
        add(tr("Salin tautan", "Copy link")) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("url", webUrl(i)))
            Dialogs.toast(ctx, tr("Tautan disalin.", "Link copied."))
        }
        add(tr("Bagikan tautan", "Share link")) {
            val s = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl(i))
            ctx.startActivity(Intent.createChooser(s, null))
        }
        Dialogs.choose(ctx, i.name, acts.map { it.first }) { acts[it].second() }
    }

    private fun detail(i: ContentItem) {
        val g = gh ?: return
        val refNow = ref
        work({ ContentsApi.history(g, refNow, i.path, 1).firstOrNull() }) { c ->
            val sb = StringBuilder()
            sb.append(tr("Nama: ", "Name: ")).append(i.name).append("\n")
            sb.append(tr("Path: ", "Path: ")).append("/").append(i.path).append("\n")
            sb.append(tr("Jenis: ", "Type: ")).append(if (i.isDir) tr("Folder", "Folder") else i.type).append("\n")
            if (!i.isDir) sb.append(tr("Ukuran: ", "Size: ")).append(fmtBytes(i.size)).append(" (").append(i.size).append(" B)").append("\n")
            sb.append(tr("Ref: ", "Ref: ")).append(refNow).append("\n")
            if (i.sha.isNotEmpty()) sb.append("SHA: ").append(i.sha).append("\n")
            if (c != null) {
                sb.append("\n").append(tr("Commit terakhir:", "Latest commit:")).append("\n")
                sb.append(c.sha).append("  ").append(c.message).append("\n")
                sb.append(c.author).append(" · ").append(fmtTime(c.time))
            }
            Dialogs.info(ctx, tr("Detail", "Details"), sb.toString())
        }
    }

    private fun history(i: ContentItem?) {
        val g = gh ?: return
        val refNow = ref
        val path = i?.path ?: ""
        work({ ContentsApi.history(g, refNow, path, 30) }) { list ->
            if (list.isEmpty()) {
                Dialogs.toast(ctx, tr("Tidak ada riwayat.", "No history."))
            } else {
                Dialogs.choose(ctx, tr("Riwayat commit", "Commit history"), list.map { it.sha + "  " + it.message }) { n ->
                    val c = list[n]
                    Dialogs.info(ctx, c.sha, c.message + "\n\n" + c.author + " · " + fmtTime(c.time) + "\n" + c.url)
                }
            }
        }
    }

    private fun deleteItem(i: ContentItem) {
        val g = gh ?: return
        val refNow = ref
        Dialogs.confirm(
            ctx, tr("Hapus file ini?", "Delete this file?"),
            i.path + "\n\n" + tr("Menghapus file membuat satu commit di branch ", "Deleting the file creates one commit on branch ") + refNow + ".",
            tr("Hapus", "Delete")
        ) {
            Dialogs.prompt(ctx, tr("Pesan commit", "Commit message"), tr("Pesan commit", "Commit message"), "Delete " + i.name) { msg ->
                if (msg.isNotEmpty()) work({ ContentsApi.deleteFile(g, refNow, i.path, i.sha, msg) }) { load() }
            }
        }
    }

    private fun newFile() {
        val g = gh
        if (g == null) {
            Dialogs.toast(ctx, tr("Tunggu sampai isi repository termuat.", "Wait until the repository has loaded."))
            return
        }
        if (isTag) {
            Dialogs.info(ctx, tr("File baru", "New file"), tr("Tag tidak bisa diubah. Pilih sebuah branch dulu.", "Tags cannot be changed. Pick a branch first."))
            return
        }
        val refNow = ref
        var etName: EditText? = null
        var etBody: EditText? = null
        var etMsg: EditText? = null
        Dialogs.form(ctx, tr("File baru", "New file"), "Commit", { box ->
            etName = box.input(tr("Nama file (boleh memuat folder, mis. docs/a.md)", "File name (may include folders, e.g. docs/a.md)"))
            etBody = box.input(tr("Isi file", "File content"), "", true)
            etMsg = box.input(tr("Pesan commit (opsional)", "Commit message (optional)"))
        }) {
            val name = etName?.text?.toString()?.trim().orEmpty()
            if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                Dialogs.toast(ctx, tr("Nama file tidak valid", "Invalid file name"))
            } else {
                val path = if (dirPath.isEmpty()) name else "$dirPath/$name"
                val body = etBody?.text?.toString().orEmpty()
                val msg = etMsg?.text?.toString()?.trim().orEmpty().ifEmpty { "Add $name" }
                work({ ContentsApi.putFile(g, refNow, path, msg, body.toByteArray(), null) }) { load() }
            }
        }
    }

    private fun downloadItem(i: ContentItem) {
        val g = gh ?: return
        val dir = Prefs.downloadDir
        if (dir.isBlank()) {
            DownloadUi.noFolder(ctx)
            return
        }
        val refNow = ref
        work({
            val dest = FileOps.uniqueFile(File(dir), i.name)
            ContentsApi.downloadFile(g, refNow, i.path, dest)
            dest
        }) { dest -> Dialogs.result(ctx, true, tr("Tersimpan: ", "Saved: ") + dest.absolutePath) }
    }

    private fun downloadZip() {
        val g = gh
        if (g == null) {
            Dialogs.toast(ctx, tr("Tunggu sampai isi repository termuat.", "Wait until the repository has loaded."))
            return
        }
        val dir = Prefs.downloadDir
        if (dir.isBlank()) {
            DownloadUi.noFolder(ctx)
            return
        }
        val refNow = ref
        work({
            val dest = FileOps.uniqueFile(File(dir), g.repo + "-" + refNow.replace('/', '_') + ".zip")
            ContentsApi.downloadZip(g, refNow, dest)
            dest
        }) { dest -> Dialogs.result(ctx, true, tr("Tersimpan: ", "Saved: ") + dest.absolutePath) }
    }
}
