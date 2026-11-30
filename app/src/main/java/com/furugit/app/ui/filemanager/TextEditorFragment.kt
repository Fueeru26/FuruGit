package com.furugit.app.ui.filemanager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileOps
import com.furugit.app.ui.blame.BlameFragment
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.onChange
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.withAlpha
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pratinjau dan editor file teks. Isi dibagi 50 baris per halaman (seperti pratinjau log run). Kolom cari punya tombol
 * "<" dan ">" untuk pindah ke kata sebelum / sesudahnya di seluruh file. Mengedit dilakukan per halaman: ubah 50 baris
 * itu lalu "Simpan halaman" menulis seluruh file kembali.
 */
class TextEditorFragment : BaseFragment() {
    companion object {
        private val hooks = HashMap<String, (File) -> Unit>()

        /** [readOnly] menyembunyikan tombol edit; [onSaved] dipanggil setelah halaman berhasil disimpan ke berkas. */
        fun of(path: String, readOnly: Boolean = false, onSaved: ((File) -> Unit)? = null): TextEditorFragment {
            val f = TextEditorFragment()
            val b = Bundle()
            b.putString("path", path)
            b.putBoolean("ro", readOnly)
            f.arguments = b
            if (onSaved != null) hooks[path] = onSaved else hooks.remove(path)
            return f
        }
    }

    private class Parsed(val lines: MutableList<String>, val crlf: Boolean, val endsNl: Boolean)

    private val pageSize = 50
    private lateinit var file: File
    private var lines: MutableList<String> = mutableListOf("")
    private var crlf = false
    private var endsNl = false
    private var page = 0
    private var editing = false
    private var dirty = false
    private var query = ""
    private var hits: List<IntArray> = emptyList()
    private var hitPos = -1
    private var bodyBox: LinearLayout? = null
    private var actionBox: LinearLayout? = null
    private var status: TextView? = null
    private var viewTv: TextView? = null
    private var lineOffsets = IntArray(0)

    override fun refresh() {
        content.removeAllViews()
        editing = false
        dirty = false
        file = File(arguments?.getString("path") ?: "")
        content.hint(tr("Memuat berkas…", "Loading file…"))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val p = withContext(Dispatchers.IO) { read(file) }
                if (view == null) return@launch
                lines = p.lines
                crlf = p.crlf
                endsNl = p.endsNl
                query = ""
                hits = emptyList()
                hitPos = -1
                build()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    content.removeAllViews()
                    content.hint(e.friendly())
                    if (file.isFile) content.button(tr("Buka dengan aplikasi lain", "Open with another app")) { FileIntents.open(ctx, file) }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun read(f: File): Parsed {
        if (!f.isFile) throw GitUserError(tr("Berkas tidak ditemukan.", "File not found."))
        if (f.length() > FileOps.MAX_TEXT) throw GitUserError(tr("Berkas terlalu besar untuk pratinjau teks (maksimal 10 MB).", "The file is too large for a text preview (10 MB max)."))
        if (FileOps.isBinary(f)) throw GitUserError(tr("Berkas ini bukan teks (berisi data biner).", "This file is not text (it contains binary data)."))
        val raw = f.readText()
        val hasCrlf = raw.contains("\r\n")
        val norm = raw.replace("\r\n", "\n").replace('\r', '\n')
        if (norm.isEmpty()) return Parsed(mutableListOf(""), hasCrlf, false)
        val nl = norm.endsWith("\n")
        val body = if (nl) norm.dropLast(1) else norm
        return Parsed(body.split("\n").toMutableList(), hasCrlf, nl)
    }

    override val canPullRefresh: Boolean get() = !editing

    private val canEdit: Boolean get() = arguments?.getBoolean("ro") != true && file.canWrite() && file.length() <= FileOps.MAX_EDIT

    // ───────────── susunan layar ─────────────

    private fun build() {
        content.removeAllViews()
        content.label(file.name, 16f, bold = true)
        content.hint(file.absolutePath)
        content.card {
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val box = LinearLayout(context)
            box.orientation = LinearLayout.VERTICAL
            val et = box.input(tr("Cari kata", "Find word"), query)
            et.imeOptions = EditorInfo.IME_ACTION_SEARCH
            et.setOnEditorActionListener { _, _, _ ->
                step(et.text.toString().trim(), 1)
                true
            }
            row.addView(box, LinearLayout.LayoutParams(0, WRAP, 1f))
            val prev = row.button("<", true) { step(et.text.toString().trim(), -1) }
            val next = row.button(">", true) { step(et.text.toString().trim(), 1) }
            for (b in listOf(prev, next)) {
                (b.layoutParams as LinearLayout.LayoutParams).apply {
                    width = context.dp(48)
                    weight = 0f
                    marginStart = context.dp(8)
                    marginEnd = 0
                }
            }
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            status = hint("")
        }
        bodyBox = content.card { }
        val ab = LinearLayout(ctx)
        ab.orientation = LinearLayout.VERTICAL
        content.addView(ab, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(16) })
        actionBox = ab
        renderBody()
    }

    override fun handleBack(): Boolean {
        if (!editing) return false
        if (dirty) {
            Dialogs.confirm(ctx, tr("Buang perubahan?", "Discard changes?"), tr("Perubahan di halaman ini belum disimpan.", "Changes on this page are not saved."), tr("Buang", "Discard")) { cancelEdit() }
        } else {
            cancelEdit()
        }
        return true
    }

    private fun cancelEdit() {
        editing = false
        dirty = false
        renderBody()
    }

    private fun pageCount(): Int = maxOf(1, (lines.size + pageSize - 1) / pageSize)

    private fun renderBody() {
        val box = bodyBox ?: return
        val act = actionBox ?: return
        box.removeAllViews()
        act.removeAllViews()
        val pages = pageCount()
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(lines.size, from + pageSize)
        if (editing) renderEdit(box, act, from, to) else renderView(box, act, from, to, pages)
    }

    private fun renderView(box: LinearLayout, act: LinearLayout, from: Int, to: Int, pages: Int) {
        val pal = Pal.of(ctx)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderBody()
        }
        box.hint(tr("Baris ${from + 1}–$to dari ${lines.size}", "Lines ${from + 1}–$to of ${lines.size}"))
        val digits = lines.size.toString().length
        val sb = SpannableStringBuilder()
        lineOffsets = IntArray(to - from)
        for (i in from until to) {
            val prefix = String.format("%" + digits + "d  ", i + 1)
            val ps = sb.length
            sb.append(prefix)
            sb.setSpan(ForegroundColorSpan(pal.muted), ps, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val ls = sb.length
            lineOffsets[i - from] = ls
            sb.append(lines[i])
            if (i < to - 1) sb.append('\n')
        }
        for ((idx, h) in hits.withIndex()) {
            val li = h[0]
            if (li < from || li >= to) continue
            val base = lineOffsets[li - from]
            val len = lines[li].length
            val s = base + h[1].coerceAtMost(len)
            val e = base + h[2].coerceAtMost(len)
            if (e > s) sb.setSpan(BackgroundColorSpan(pal.accent.withAlpha(if (idx == hitPos) 170 else 70)), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val tv = TextView(ctx)
        tv.text = sb
        tv.textSize = 11f
        tv.typeface = Typeface.MONOSPACE
        tv.setTextColor(pal.text)
        tv.setTextIsSelectable(true)
        box.addView(tv, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(8) })
        viewTv = tv
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            renderBody()
            scrollTop()
        }
        act.hrow {
            if (canEdit) button(tr("Edit halaman", "Edit page")) {
                editing = true
                dirty = false
                renderBody()
            }
            button(tr("Ke baris…", "Go to line…"), true) { goToLine() }
        }
        act.hrow {
            button(tr("Salin halaman", "Copy page"), true) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("text", lines.subList(from, to).joinToString("\n")))
                Dialogs.toast(ctx, tr("Halaman disalin.", "Page copied."))
            }
            button(tr("Buka dengan aplikasi lain", "Open with another app"), true) { FileIntents.open(ctx, file) }
        }
        val rel = BlameFragment.relPath(file)
        if (rel != null && arguments?.getBoolean("ro") != true) {
            act.button("Blame", true) { (requireActivity() as MainActivity).push(BlameFragment.of(rel), "Blame") }
        }
        if (!file.canWrite()) act.hint(tr("Berkas ini hanya-baca.", "This file is read-only."))
        else if (file.length() > FileOps.MAX_EDIT) act.hint(tr("Berkas lebih dari 5 MB: hanya pratinjau.", "File is over 5 MB: preview only."))
    }

    private fun renderEdit(box: LinearLayout, act: LinearLayout, from: Int, to: Int) {
        box.hint(tr("Mengedit baris ${from + 1}–$to. \"Simpan halaman\" menulis seluruh berkas.", "Editing lines ${from + 1}–$to. \"Save page\" writes the whole file."))
        val et = box.input(tr("Isi halaman", "Page text"), lines.subList(from, to).joinToString("\n"), true)
        et.minLines = 12
        et.gravity = Gravity.TOP
        et.typeface = Typeface.MONOSPACE
        et.textSize = 12f
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        et.onChange { dirty = true }
        act.hrow {
            button(tr("Batal", "Cancel"), true) { handleBack() }
            button(tr("Simpan halaman", "Save page")) { savePage(et.text.toString(), from, to) }
        }
    }

    private fun savePage(text: String, from: Int, to: Int) {
        val repl = if (text.isEmpty()) emptyList() else text.split("\n")
        lines.subList(from, to).clear()
        lines.addAll(from, repl)
        if (lines.isEmpty()) lines.add("")
        val sep = if (crlf) "\r\n" else "\n"
        val out = lines.joinToString(sep) + (if (endsNl) sep else "")
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                withContext(Dispatchers.IO) { file.writeText(out) }
                if (view == null) return@launch
                editing = false
                dirty = false
                hits = emptyList()
                hitPos = -1
                status?.text = ""
                renderBody()
                Dialogs.toast(ctx, tr("Tersimpan.", "Saved."))
                act.markOthersDirty(this@TextEditorFragment)
                hooks[file.absolutePath]?.invoke(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) Dialogs.result(ctx, false, e.friendly())
            } finally {
                act.setBusy(false)
            }
        }
    }

    // ───────────── pencarian ─────────────

    /** Cocok kata ke-berikut ([delta] 1) atau sebelumnya (-1) di seluruh berkas; mencari ulang bila kata berubah. */
    private fun step(q: String, delta: Int) {
        if (editing) {
            Dialogs.toast(ctx, tr("Simpan atau batalkan edit dulu.", "Save or cancel the edit first."))
            return
        }
        if (q.isEmpty()) {
            query = ""
            hits = emptyList()
            hitPos = -1
            status?.text = ""
            renderBody()
            return
        }
        if (q != query) {
            query = q
            val snapshot = lines
            val act = requireActivity() as MainActivity
            viewLifecycleOwner.lifecycleScope.launch {
                act.setBusy(true)
                try {
                    val found = withContext(Dispatchers.Default) { findAll(snapshot, q) }
                    if (view == null) return@launch
                    hits = found
                    hitPos = if (found.isEmpty()) -1 else if (delta >= 0) 0 else found.size - 1
                    showHit()
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    act.setBusy(false)
                }
            }
        } else if (hits.isNotEmpty()) {
            hitPos = (hitPos + delta + hits.size) % hits.size
            showHit()
        } else {
            showHit()
        }
    }

    private fun findAll(src: List<String>, q: String): List<IntArray> {
        val out = ArrayList<IntArray>()
        val ql = q.lowercase()
        for (i in src.indices) {
            val l = src[i].lowercase()
            var from = 0
            while (true) {
                val idx = l.indexOf(ql, from)
                if (idx < 0) break
                out.add(intArrayOf(i, idx, idx + ql.length))
                if (out.size >= 5000) return out
                from = idx + maxOf(1, ql.length)
            }
        }
        return out
    }

    private fun showHit() {
        val st = status
        if (hits.isEmpty()) {
            st?.text = tr("Tidak ditemukan.", "No match.")
            renderBody()
            return
        }
        val h = hits[hitPos]
        page = h[0] / pageSize
        st?.text = tr("Cocok ", "Match ") + (hitPos + 1) + " / " + hits.size + (if (hits.size >= 5000) "+" else "") + " · " + tr("baris ", "line ") + (h[0] + 1)
        renderBody()
        scrollToLine(h[0], h[1])
    }

    private fun goToLine() {
        Dialogs.prompt(ctx, tr("Ke baris", "Go to line"), "1 – " + lines.size) { s ->
            val n = s.toIntOrNull()
            if (n != null) {
                val li = (n - 1).coerceIn(0, lines.size - 1)
                page = li / pageSize
                renderBody()
                scrollToLine(li, 0)
            }
        }
    }

    private fun scrollTop() {
        val sv = content.parent as? ScrollView ?: return
        sv.post { sv.smoothScrollTo(0, (bodyBox?.top ?: 0)) }
    }

    /** Menggulir ke baris [li] (kolom [col]) pada halaman yang sedang tampil. */
    private fun scrollToLine(li: Int, col: Int) {
        val tv = viewTv ?: return
        val sv = content.parent as? ScrollView ?: return
        val idx = li - page * pageSize
        if (idx < 0 || idx >= lineOffsets.size) return
        tv.post {
            val layout = tv.layout ?: return@post
            val off = (lineOffsets[idx] + col).coerceIn(0, maxOf(0, tv.text.length - 1))
            val y = (bodyBox?.top ?: 0) + tv.top + layout.getLineTop(layout.getLineForOffset(off))
            sv.smoothScrollTo(0, maxOf(0, y - sv.height / 3))
        }
    }
}
