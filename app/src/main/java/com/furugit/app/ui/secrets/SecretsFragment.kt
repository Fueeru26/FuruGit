package com.furugit.app.ui.secrets

import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.secrets.SecretInfo
import com.furugit.app.github.secrets.SecretsApi
import com.furugit.app.github.secrets.VariableInfo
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Secrets & Variabel: Actions secrets dan variables tingkat repository. Nilai secret dienkripsi di HP (sealed box)
 * sebelum dikirim dan tidak pernah bisa dibaca kembali dari GitHub; variabel bisa dilihat dan diubah.
 */
class SecretsFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private var gh: GhRepo? = null
    private val feature get() = tr("Secrets & Variabel", "Secrets & Variables")
    private val nameRe = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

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

    private fun validName(n: String): Boolean = nameRe.matches(n) && !n.uppercase().startsWith("GITHUB_")

    private fun badName() {
        Dialogs.toast(
            ctx,
            tr("Nama hanya huruf, angka, dan _, tidak diawali angka atau GITHUB_", "Names use letters, digits and _ only, and cannot start with a digit or GITHUB_")
        )
    }

    override fun refresh() {
        content.removeAllViews()
        gh = null
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        body.hint(tr("Memuat secrets dan variabel…", "Loading secrets and variables…"))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val g = GhRest.repoFor(GitRemote.remoteUrl(r.path), feature, "Secrets / Variables")
                gh = g
                val secrets = runCatching { SecretsApi.listSecrets(g) }
                val vars = runCatching { SecretsApi.listVariables(g) }
                val cancel = secrets.exceptionOrNull() as? CancellationException ?: vars.exceptionOrNull() as? CancellationException
                if (cancel != null) throw cancel
                if (view == null) return@launch
                render(g, body, secrets, vars)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    body.removeAllViews()
                    body.hint(e.friendly())
                    body.button(tr("Coba lagi", "Retry")) { refresh() }
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun render(g: GhRepo, body: LinearLayout, secrets: Result<List<SecretInfo>>, vars: Result<List<VariableInfo>>) {
        body.removeAllViews()
        body.title("Secrets")
        body.hint(tr("Nilai secret tidak bisa dilihat lagi setelah disimpan; hanya bisa diganti atau dihapus.", "A secret value cannot be viewed after saving; it can only be replaced or deleted."))
        body.button(tr("Secret baru", "New secret")) { secretForm(g, null) }
        val sl = secrets.getOrNull()
        if (sl == null) {
            body.hint(secrets.exceptionOrNull().let { it?.friendly() ?: "" })
        } else {
            if (sl.isEmpty()) body.hint(tr("Belum ada secret.", "No secrets yet."))
            for (s in sl) body.rowCard(R.drawable.ic_secret, s.name, tr("Diperbarui ", "Updated ") + fmtTime(s.updated), onClick = { secretActions(g, s) })
        }
        body.title(tr("Variabel", "Variables"))
        body.hint(tr("Variabel tersedia di workflow sebagai vars.NAMA dan nilainya bisa dilihat.", "Variables are available in workflows as vars.NAME and their values can be viewed."))
        body.button(tr("Variabel baru", "New variable")) { variableForm(g, null) }
        val vl = vars.getOrNull()
        if (vl == null) {
            body.hint(vars.exceptionOrNull().let { it?.friendly() ?: "" })
        } else {
            if (vl.isEmpty()) body.hint(tr("Belum ada variabel.", "No variables yet."))
            for (v in vl) body.rowCard(R.drawable.ic_secret, v.name, v.value.take(60).replace('\n', ' '), onClick = { variableActions(g, v) })
        }
    }

    // ───────────── secrets ─────────────

    private fun secretActions(g: GhRepo, s: SecretInfo) {
        Dialogs.choose(ctx, s.name, listOf(tr("Ganti nilai", "Replace value"), tr("Hapus", "Delete"))) {
            if (it == 0) secretForm(g, s.name) else {
                Dialogs.confirm(ctx, tr("Hapus secret?", "Delete the secret?"), s.name, tr("Hapus", "Delete")) {
                    work({ SecretsApi.deleteSecret(g, s.name) }) { refresh() }
                }
            }
        }
    }

    private fun secretForm(g: GhRepo, existing: String?) {
        var etName: EditText? = null
        var etValue: EditText? = null
        Dialogs.form(ctx, existing ?: tr("Secret baru", "New secret"), tr("Simpan", "Save"), { box ->
            etName = if (existing == null) box.input(tr("Nama (mis. API_KEY)", "Name (e.g. API_KEY)")) else null
            etValue = box.input(tr("Nilai secret", "Secret value"), "", false, true)
        }) {
            val name = existing ?: etName?.text?.toString()?.trim().orEmpty()
            val value = etValue?.text?.toString().orEmpty()
            if (!validName(name)) badName()
            else if (value.isEmpty()) Dialogs.toast(ctx, tr("Nilai wajib diisi", "A value is required"))
            else work({ SecretsApi.putSecret(g, name, value) }) { refresh() }
        }
    }

    // ───────────── variables ─────────────

    private fun variableActions(g: GhRepo, v: VariableInfo) {
        Dialogs.choose(ctx, v.name, listOf(tr("Lihat nilai", "View value"), tr("Ubah nilai", "Edit value"), tr("Hapus", "Delete"))) {
            when (it) {
                0 -> Dialogs.info(ctx, v.name, v.value.ifEmpty { tr("(kosong)", "(empty)") })
                1 -> variableForm(g, v)
                else -> Dialogs.confirm(ctx, tr("Hapus variabel?", "Delete the variable?"), v.name, tr("Hapus", "Delete")) {
                    work({ SecretsApi.deleteVariable(g, v.name) }) { refresh() }
                }
            }
        }
    }

    private fun variableForm(g: GhRepo, existing: VariableInfo?) {
        var etName: EditText? = null
        var etValue: EditText? = null
        Dialogs.form(ctx, existing?.name ?: tr("Variabel baru", "New variable"), tr("Simpan", "Save"), { box ->
            etName = if (existing == null) box.input(tr("Nama (mis. APP_ENV)", "Name (e.g. APP_ENV)")) else null
            etValue = box.input(tr("Nilai", "Value"), existing?.value ?: "", true)
        }) {
            val name = existing?.name ?: etName?.text?.toString()?.trim().orEmpty()
            val value = etValue?.text?.toString().orEmpty()
            if (!validName(name)) badName()
            else work({
                if (existing == null) SecretsApi.createVariable(g, name, value) else SecretsApi.updateVariable(g, name, value)
            }) { refresh() }
        }
    }
}
