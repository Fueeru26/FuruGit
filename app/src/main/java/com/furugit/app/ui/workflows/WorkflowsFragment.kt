package com.furugit.app.ui.workflows

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.github.actions.ActionsApi
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.actions.RunWatcher
import com.furugit.app.github.contents.ContentsApi
import com.furugit.app.github.workflows.RemoteWorkflow
import com.furugit.app.github.workflows.WorkflowScanner
import com.furugit.app.github.workflows.WorkflowsApi
import com.furugit.app.ui.actions.RunLogFragment
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.dropdown
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.onChange
import com.furugit.app.ui.components.openLink
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import com.furugit.app.ui.filemanager.TextEditorFragment
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pengelola Workflow: daftar workflow di GitHub, jalankan manual (workflow_dispatch dengan input), aktifkan /
 * nonaktifkan, riwayat run, serta lihat atau edit file YAML-nya.
 */
class WorkflowsFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private var gh: GhRepo? = null
    private val feature get() = tr("Pengelola Workflow", "Workflow Manager")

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
        val list = LinearLayout(ctx)
        list.orientation = LinearLayout.VERTICAL
        list.clipChildren = false
        content.addView(list, LinearLayout.LayoutParams(MATCH, WRAP))
        list.hint(tr("Memuat workflow…", "Loading workflows…"))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val g = repoOf(r)
                val items = WorkflowsApi.list(g)
                if (view == null) return@launch
                list.removeAllViews()
                if (items.isEmpty()) list.hint(tr("Belum ada workflow di repository ini.", "No workflows in this repository yet."))
                for (wf in items) {
                    list.rowCard(
                        R.drawable.ic_actions, wf.name,
                        (if (wf.active) tr("Aktif", "Active") else tr("Nonaktif", "Disabled")) + " · " + wf.path,
                        onClick = { actions(g, wf) }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    list.removeAllViews()
                    list.hint(e.friendly())
                    list.button(tr("Coba lagi", "Retry")) { refresh() }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun actions(g: GhRepo, wf: RemoteWorkflow) {
        val acts = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            acts.add(Pair(label, action))
        }
        if (wf.active) add(tr("Jalankan…", "Run…")) { runDialog(g, wf) }
        add(tr("Riwayat run", "Run history")) { runs(g, wf) }
        add(tr("Lihat YAML", "View YAML")) { openYaml(g, wf, false) }
        add(tr("Edit YAML dan commit", "Edit YAML and commit")) { openYaml(g, wf, true) }
        add(if (wf.active) tr("Nonaktifkan", "Disable") else tr("Aktifkan", "Enable")) { toggle(g, wf) }
        add(tr("Buka di GitHub", "Open on GitHub")) { ctx.openLink(wf.url) }
        add(tr("Salin tautan", "Copy link")) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("url", wf.url))
            Dialogs.toast(ctx, tr("Tautan disalin.", "Link copied."))
        }
        Dialogs.choose(ctx, wf.name, acts.map { it.first }) { acts[it].second() }
    }

    private fun toggle(g: GhRepo, wf: RemoteWorkflow) {
        val title = if (wf.active) tr("Nonaktifkan workflow?", "Disable the workflow?") else tr("Aktifkan workflow?", "Enable the workflow?")
        sure(title, wf.name, if (wf.active) tr("Nonaktifkan", "Disable") else tr("Aktifkan", "Enable")) {
            work({ WorkflowsApi.setEnabled(g, wf.id, !wf.active) }) { refresh() }
        }
    }

    private fun runs(g: GhRepo, wf: RemoteWorkflow) {
        work({ ActionsApi.runs(g, null, 15, wf.id.toString()) }) { list ->
            if (list.isEmpty()) {
                Dialogs.toast(ctx, tr("Belum ada run.", "No runs yet."))
            } else {
                val labels = list.map { "#" + it.number + "  " + (it.conclusion ?: it.status) + " · " + it.branch + " · " + fmtTime(it.time) }
                Dialogs.choose(ctx, tr("Riwayat run", "Run history"), labels) { n ->
                    val f = RunLogFragment()
                    f.arguments = Bundle().apply { putLong("run", list[n].id) }
                    (requireActivity() as MainActivity).push(f, tr("Log", "Log") + " " + wf.name + " #" + list[n].number)
                }
            }
        }
    }

    private fun cacheFile(wf: RemoteWorkflow): File = File(ctx.cacheDir, "workflows/" + wf.file)

    private fun openYaml(g: GhRepo, wf: RemoteWorkflow, edit: Boolean) {
        work({
            val ref = ContentsApi.defaultBranch(g)
            val f = cacheFile(wf)
            ContentsApi.downloadFile(g, ref, wf.path, f)
            Triple(ref, f, if (edit) ContentsApi.fileSha(g, ref, wf.path) else "")
        }) { (ref, f, firstSha) ->
            if (!edit) {
                (requireActivity() as MainActivity).push(TextEditorFragment.of(f.absolutePath, true), wf.file)
            } else {
                var sha = firstSha
                val hook: (File) -> Unit = { saved ->
                    Dialogs.prompt(ctx, tr("Pesan commit", "Commit message"), tr("Pesan commit", "Commit message"), "Update " + wf.file) { msg ->
                        if (msg.isNotEmpty()) {
                            work({
                                val bytes = withContext(Dispatchers.IO) { saved.readBytes() }
                                ContentsApi.putFile(g, ref, wf.path, msg, bytes, sha)
                            }) { newSha ->
                                if (newSha.isNotEmpty()) sha = newSha
                                Dialogs.toast(ctx, tr("Commit terkirim ke ", "Commit pushed to ") + ref)
                            }
                        }
                    }
                }
                (requireActivity() as MainActivity).push(TextEditorFragment.of(f.absolutePath, false, hook), wf.file)
            }
        }
    }

    /** Memilih branch dan mengisi input workflow_dispatch (dibaca dari YAML di branch utama), lalu menjalankan. */
    private fun runDialog(g: GhRepo, wf: RemoteWorkflow) {
        work({
            val def = ContentsApi.defaultBranch(g)
            val branches = ContentsApi.refs(g).branches.ifEmpty { listOf(def) }
            val f = cacheFile(wf)
            ContentsApi.downloadFile(g, def, wf.path, f)
            Triple(def, branches, WorkflowScanner.parseWorkflow(f))
        }) { (def, branches, lw) ->
            if (!lw.dispatch) {
                Dialogs.info(
                    ctx, wf.name,
                    tr("Workflow ini tidak punya pemicu workflow_dispatch, jadi tidak bisa dijalankan manual.", "This workflow has no workflow_dispatch trigger, so it cannot be run manually.")
                )
                return@work
            }
            var sel = branches.indexOf(def).coerceAtLeast(0)
            val values = LinkedHashMap<String, String>()
            for (inp in lw.inputs) {
                values[inp.name] = when {
                    inp.default.isNotBlank() -> inp.default
                    inp.type == "boolean" -> "false"
                    inp.type == "choice" && inp.options.isNotEmpty() -> inp.options[0]
                    else -> ""
                }
            }
            Dialogs.form(ctx, tr("Jalankan ", "Run ") + wf.name, tr("Jalankan", "Run"), { box ->
                box.label(tr("Di branch", "On branch"), 13f, dim = true)
                box.dropdown(branches, sel) { sel = it }
                for (inp in lw.inputs) {
                    val title = inp.name + (if (inp.description.isNotBlank()) "  ·  " + inp.description else "")
                    when (inp.type) {
                        "boolean" -> {
                            val cb = CheckBox(ctx)
                            cb.text = title
                            cb.isChecked = values[inp.name] == "true"
                            cb.setOnCheckedChangeListener { _, on -> values[inp.name] = if (on) "true" else "false" }
                            box.addView(cb)
                        }
                        "choice" -> {
                            box.label(title, 13f, dim = true)
                            box.dropdown(inp.options, inp.options.indexOf(values[inp.name]).coerceAtLeast(0)) { i -> values[inp.name] = inp.options[i] }
                        }
                        else -> {
                            val et: EditText = box.input(title, values[inp.name] ?: "")
                            et.onChange { values[inp.name] = it }
                        }
                    }
                }
            }) {
                val branch = branches[sel]
                val inputs = values.filter { it.value.isNotEmpty() }
                work({
                    ActionsApi.dispatch(g, wf.id.toString(), branch, inputs)
                    RunWatcher.kick(g)
                }) { Dialogs.toast(ctx, tr("Workflow dijalankan di branch ", "Workflow started on branch ") + branch) }
            }
        }
    }
}
