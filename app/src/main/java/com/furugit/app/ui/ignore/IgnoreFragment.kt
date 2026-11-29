package com.furugit.app.ui.ignore

import android.graphics.Typeface
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import com.furugit.app.R
import com.furugit.app.core.common.tr
import com.furugit.app.git.ignore.GitIgnore
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import com.furugit.app.ui.components.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ignore & Atribut: ubah .gitignore dan .gitattributes, serta lepas file ter-track yang cocok aturan ignore. */
class IgnoreFragment : BaseFragment() {

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        fileCard(r, GitIgnore.IGNORE, tr("Pola file dan folder yang tidak dilacak Git.", "Patterns of files and folders Git does not track."))
        fileCard(r, GitIgnore.ATTRIBUTES, tr("Aturan per jenis file, mis. akhir baris atau berkas biner.", "Per-file-type rules, such as line endings or binary files."))
        content.title(tr("File ter-track yang ter-ignore", "Tracked but ignored files"))
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        gitQuiet("Memeriksa file", { GitRepository.use(r.path) { GitIgnore.trackedIgnored(it) } }) { files -> renderTracked(r, body, files) }
    }

    private fun fileCard(r: RepoEntry, name: String, desc: String) {
        val text = GitIgnore.read(r.path, name)
        val state = if (text == null) tr("Belum ada. Ketuk untuk membuat.", "Not created yet. Tap to create.")
        else GitIgnore.ruleCount(text).toString() + " " + tr("baris aturan", "rules")
        content.rowCard(R.drawable.ic_ignore, name, desc + "\n" + state, onClick = { fileActions(r, name) })
    }

    private fun fileActions(r: RepoEntry, name: String) {
        val acts = listOf(tr("Ubah isi", "Edit"), tr("Tambah pola", "Add a pattern"), tr("Tambah dari templat", "Add from a template"))
        Dialogs.choose(ctx, name, acts) {
            when (it) {
                0 -> edit(r, name)
                1 -> addPattern(r, name)
                else -> template(r, name)
            }
        }
    }

    private fun edit(r: RepoEntry, name: String) {
        var et: EditText? = null
        Dialogs.form(ctx, name, tr("Simpan", "Save"), { box ->
            val e = box.input(name, GitIgnore.read(r.path, name).orEmpty(), true)
            e.minLines = 10
            e.gravity = Gravity.TOP
            e.typeface = Typeface.MONOSPACE
            et = e
        }) {
            val text = et?.text?.toString().orEmpty()
            git(tr("Simpan ", "Save ") + name, { withContext(Dispatchers.IO) { GitIgnore.write(r.path, name, text) } }) { refresh() }
        }
    }

    private fun addPattern(r: RepoEntry, name: String) {
        val hint = if (name == GitIgnore.IGNORE) tr("Pola, mis. build/ atau *.log", "Pattern, e.g. build/ or *.log")
        else tr("Aturan, mis. *.png binary", "Rule, e.g. *.png binary")
        Dialogs.prompt(ctx, tr("Tambah pola", "Add a pattern"), hint) { line ->
            if (line.isNotEmpty()) {
                git(tr("Tambah pola ke ", "Add pattern to ") + name, { withContext(Dispatchers.IO) { GitIgnore.append(r.path, name, listOf(line)) } }) { refresh() }
            }
        }
    }

    private fun template(r: RepoEntry, name: String) {
        val list = if (name == GitIgnore.IGNORE) GitIgnore.ignoreTemplates() else GitIgnore.attributeTemplates()
        Dialogs.choose(ctx, tr("Pilih templat", "Pick a template"), list.map { it.name }) { i ->
            val t = list[i]
            git(tr("Tambah templat ke ", "Add template to ") + name, { withContext(Dispatchers.IO) { GitIgnore.append(r.path, name, t.lines) } }) { refresh() }
        }
    }

    private fun renderTracked(r: RepoEntry, body: LinearLayout, files: List<String>) {
        body.removeAllViews()
        if (files.isEmpty()) {
            body.hint(tr("Tidak ada file ter-track yang cocok dengan aturan ignore.", "No tracked file matches the ignore rules."))
            return
        }
        body.hint(
            tr(
                "Aturan ignore tidak berlaku bagi file yang sudah ter-track. Lepas dari pelacakan agar file ini berhenti ikut di commit (file di disk tidak dihapus).",
                "Ignore rules do not apply to files that are already tracked. Untrack them so they stop being committed (files on disk are kept)."
            )
        )
        body.label(files.size.toString() + " " + tr("file", "files"), 14f, bold = true)
        val shown = files.take(15)
        body.label(shown.joinToString("\n") + (if (files.size > shown.size) "\n…" else ""), 12f, mono = true, dim = true)
        body.button(tr("Lepas dari pelacakan", "Untrack") + " (" + files.size + ")") {
            sure(
                tr("Lepas dari pelacakan?", "Untrack these files?"),
                tr("${files.size} file dihapus dari indeks Git; file di disk tetap ada. Commit setelahnya untuk menyimpan perubahan ini.", "${files.size} files are removed from the Git index; files on disk are kept. Commit afterwards to save this change."),
                tr("Lepas", "Untrack")
            ) {
                git("Lepas dari pelacakan", { GitRepository.use(r.path) { GitIgnore.untrack(it, files) } }) { refresh() }
            }
        }
    }
}
