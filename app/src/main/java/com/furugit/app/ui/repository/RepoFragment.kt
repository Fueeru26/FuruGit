package com.furugit.app.ui.repository

import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.common.tx
import com.furugit.app.data.preferences.Prefs
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitProgress
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.status.GitStatus
import com.furugit.app.ui.components.Badge
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.FolderPicker
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.input
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.onChange
import com.furugit.app.ui.components.rowCard
import com.furugit.app.ui.components.space
import com.furugit.app.ui.sync.SyncFragment
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RepoFragment : BaseFragment() {
    override val tabPage: Boolean get() = true

    override fun refresh() {
        content.removeAllViews()
        content.hrow {
            button("Clone") { cloneDialog() }
            button("Init", true) { initDialog() }
            button("Buka folder", true) { openDialog() }
        }

        val repos = RepoStore.list()
        if (repos.isEmpty()) {
            content.space(12)
            content.label("Belum ada repository. Clone dari GitHub, buat baru dengan Init, atau buka folder repo yang sudah ada di HP.")
        }
        val active = RepoStore.activePath
        for (r in repos) {
            val isActive = r.path == active
            val badge = if (isActive) Badge(ctx, tr("Proses", "Processing")) else null
            val col = content.rowCard(
                R.drawable.ic_github,
                r.name,
                r.path,
                onClick = {
                    if (isActive) {
                        activeTap(r)
                    } else {
                        RepoStore.activePath = r.path
                        refresh()
                    }
                },
                onLong = { removeDialog(r) },
                badge = badge
            )
            if (isActive) {
                col.space(6)
                val info = col.label("Memuat status…", 13f)
                loadInfo(r, info, badge!!)
            }
        }
        content.space(12)
        content.hint(
            tr(
                "Tap = jadikan aktif · tap repo aktif = buka tab Perubahan (atau Init / tambah Remote bila belum ada) · tekan lama = hapus dari daftar (file di HP tidak dihapus).",
                "Tap = make active · tap the active repo = open the Changes tab (or Init / add a Remote if missing) · long-press = remove from the list (files on the phone are not deleted)."
            )
        )
    }

    /**
     * Tap pada repo aktif: bila folder belum punya .git muncul jendela Init; bila sudah ada .git tetapi belum punya remote,
     * buka menu Sinkronisasi untuk menambah Remote; selain itu buka tab Perubahan.
     */
    private fun activeTap(r: RepoEntry) {
        val dir = File(r.path)
        val act = requireActivity() as MainActivity
        if (!File(dir, ".git").exists()) {
            Dialogs.confirm(
                ctx, tr("Bukan repository Git", "Not a Git repository"),
                tr("Folder ini belum punya .git. Jalankan Init di sini?", "This folder has no .git yet. Run Init here?"), "Init"
            ) {
                git("Init ${dir.name}", { GitRepository.initRepo(dir) }) { refresh() }
            }
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val noRemote = try {
                GitRepository.use(r.path) { g -> GitRemote.remotes(g).isEmpty() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                false
            }
            if (view == null) return@launch
            if (noRemote) {
                Dialogs.toast(ctx, tr("Belum ada remote. Tambahkan di Sinkronisasi.", "No remote yet. Add one in Synchronization."))
                act.push(SyncFragment(), tr("Sinkronisasi", "Synchronization"))
            } else {
                act.openTab(R.id.nav_changes)
            }
        }
    }

    /**
     * Memuat status repo aktif lalu mengecek koneksi ke remote. Penanda "Aktif" putih / hitam saat memuat,
     * hijau bila terhubung, dan menjadi "Gagal" merah bila gagal (mis. tidak ada koneksi internet).
     */
    private fun loadInfo(r: RepoEntry, tv: TextView, badge: Badge) {
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val (st, remotes) = GitRepository.use(r.path) { g -> Pair(GitStatus.status(g), GitRemote.remotes(g)) }
                val sb = StringBuilder()
                sb.append("Branch: ").append(st.branch)
                if (st.hasTracking) sb.append("  ↑").append(st.ahead).append(" ↓").append(st.behind)
                val n = st.staged.size + st.unstaged.size
                sb.append("\n").append(if (n == 0) "Bersih, tidak ada perubahan" else "$n file berubah")
                if (st.isMerging) sb.append("\nStatus: ").append(st.state)
                sb.append("\nRemote: ").append(if (remotes.isEmpty()) "(belum ada)" else remotes.joinToString { it.name + " → " + it.url })
                if (view == null) return@launch
                tv.text = tx(sb.toString())
                val url = (remotes.firstOrNull { it.name == "origin" } ?: remotes.firstOrNull())?.url
                if (url == null || GitRemote.reachable(url)) {
                    badge.set(Badge.OK, tr("Aktif", "Active"))
                } else {
                    badge.set(Badge.FAIL, tr("Gagal", "Failed"))
                    tv.text = tx(sb.toString()) + "\n" + tr("Tidak bisa terhubung ke remote (periksa koneksi internet).", "Cannot reach the remote (check your internet connection).")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) {
                    badge.set(Badge.FAIL, tr("Gagal", "Failed"))
                    tv.text = tx(e.friendly())
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun nameFromUrl(url: String): String =
        url.trim().trimEnd('/').substringAfterLast('/').substringAfterLast(':').removeSuffix(".git")

    private fun cloneDialog() {
        var parent = File(Prefs.lastParent)
        lateinit var etUrl: EditText
        lateinit var etName: EditText
        lateinit var parentLabel: TextView
        var auto = ""
        Dialogs.form(ctx, "Clone repository", "Clone", { box ->
            etUrl = box.input("URL repository (https://github.com/user/repo)")
            etName = box.input("Nama folder")
            parentLabel = box.label("Folder induk: " + parent.absolutePath, 12f, dim = true)
            box.button("Pilih folder induk", true) {
                FolderPicker.pick(ctx, parent, "Folder induk", true) {
                    parent = it
                    parentLabel.text = tx("Folder induk: {}").replace("{}", it.absolutePath)
                }
            }
            etUrl.onChange { url ->
                val n = nameFromUrl(url)
                if (etName.text.toString() == auto) etName.setText(n)
                auto = n
            }
        }) {
            val url = etUrl.text.toString().trim()
            val name = etName.text.toString().trim()
            if (url.isEmpty() || name.isEmpty()) {
                Dialogs.toast(ctx, "URL dan nama folder wajib diisi")
            } else {
                Prefs.lastParent = parent.absolutePath
                val dir = File(parent, name)
                git("Clone $url", { GitRepository.clone(url, dir, GitProgress.monitor()) }) {
                    RepoStore.add(RepoEntry(name, dir.absolutePath))
                    refresh()
                }
            }
        }
    }

    private fun initDialog() {
        FolderPicker.pick(ctx, File(Prefs.lastParent), "Pilih folder untuk Init", true) { dir ->
            sure("Jalankan Init?", tx("Membuat repository Git baru di:\n{}").replace("{}", dir.absolutePath), "Init") {
                Prefs.lastParent = dir.parentFile?.absolutePath ?: dir.absolutePath
                git("Init ${dir.name}", { GitRepository.initRepo(dir) }) {
                    RepoStore.add(RepoEntry(dir.name, dir.absolutePath))
                    refresh()
                }
            }
        }
    }

    private fun openDialog() {
        FolderPicker.pick(ctx, File(Prefs.lastParent), "Pilih folder repository", false) { dir ->
            if (File(dir, ".git").exists()) {
                Prefs.lastParent = dir.parentFile?.absolutePath ?: dir.absolutePath
                git("Buka ${dir.name}", {
                    withContext(Dispatchers.IO) { GitRepository.normalizeConfig(dir) }
                }) {
                    RepoStore.add(RepoEntry(dir.name, dir.absolutePath))
                    refresh()
                }
            } else {
                Dialogs.confirm(ctx, "Bukan repository", "Folder ini belum punya .git. Jalankan Init di sini?", "Init") {
                    git("Init ${dir.name}", { GitRepository.initRepo(dir) }) {
                        RepoStore.add(RepoEntry(dir.name, dir.absolutePath))
                        refresh()
                    }
                }
            }
        }
    }

    private fun removeDialog(r: RepoEntry) {
        Dialogs.confirm(ctx, "Hapus dari daftar?", "${r.name}\n${r.path}\n\nFile repository di HP TIDAK dihapus.", "Hapus") {
            RepoStore.remove(r.path)
            refresh()
        }
    }
}
