package com.furugit.app.ui.components

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.furugit.app.MainActivity
import com.furugit.app.core.common.ActivityLog
import com.furugit.app.core.common.OpResult
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.common.tx
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.RepoEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

abstract class BaseFragment : Fragment() {

    protected lateinit var content: LinearLayout
    protected val ctx get() = requireContext()

    /** true untuk keempat halaman tab (bilah navigasi tampil, jadi isi diberi ruang di bawah). */
    protected open val tabPage: Boolean get() = false

    /** false untuk layar yang operasinya tidak mengubah repo lokal (mis. Aksi GitHub), jadi tab lain tidak perlu dimuat ulang. */
    protected open val affectsRepo: Boolean get() = true

    /** false bila memuat ulang akan merusak keadaan layar (mis. saat mengedit teks), sehingga tarik-ke-bawah dimatikan. */
    protected open val canPullRefresh: Boolean get() = true

    private var pull: SwipeRefreshLayout? = null

    /** true bila isi layar belum dimuat atau sudah usang; dimuat saat layar tampil. */
    private var stale = true

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        stale = true
        val c = requireContext()
        val sv = ScrollView(c)
        sv.isFillViewport = true
        sv.clipChildren = false
        sv.clipToPadding = false
        sv.overScrollMode = View.OVER_SCROLL_NEVER
        content = LinearLayout(c)
        content.orientation = LinearLayout.VERTICAL
        content.clipChildren = false
        content.clipToPadding = false
        val p = c.dp(16)
        // halaman tab memberi ruang 92dp untuk bilah navigasi kaca yang melayang di atas isi
        content.setPadding(p, 0, p, p + (if (tabPage) c.dp(92) else 0))
        sv.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        sv.setOnScrollChangeListener { _, _, y, _, oy ->
            Jelly.onScrolled(y - oy)
            (activity as? MainActivity)?.onPageScroll(y - oy)
        }
        // tarik ke bawah: ikon muat ulang ikut tertarik; dilepas = halaman dimuat ulang, ikon hilang setelah selesai
        val srl = SwipeRefreshLayout(c)
        srl.addView(sv, ViewGroup.LayoutParams(MATCH, MATCH))
        srl.setColorSchemeColors(Pal.of(c).accent)
        srl.setProgressBackgroundColorSchemeColor(android.graphics.Color.WHITE)
        srl.setOnRefreshListener { pullRefresh() }
        pull = srl
        return srl
    }

    private fun pullRefresh() {
        val l = pull ?: return
        if (!canPullRefresh) {
            l.isRefreshing = false
            return
        }
        val act = activity as? MainActivity
        refresh()
        val t0 = System.currentTimeMillis()
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val check = object : Runnable {
            override fun run() {
                if (view == null) return
                val el = System.currentTimeMillis() - t0
                val idle = act == null || !act.isBusy
                if ((el >= 700 && idle) || el > 20_000) l.isRefreshing = false else h.postDelayed(this, 150)
            }
        }
        h.postDelayed(check, 300)
    }

    override fun onDestroyView() {
        pull = null
        super.onDestroyView()
    }

    /**
     * Isi dimuat sekali saja: saat layar pertama dibuat (tab langsung dimuat di latar belakang sejak aplikasi dibuka),
     * lalu hanya bila ditandai usang (setelah ada perubahan, atau internet tersambung lagi) atau diketuk ulang.
     * Berpindah tab tidak lagi memuat ulang.
     */
    override fun onResume() {
        super.onResume()
        if (stale && (tabPage || !isHidden)) {
            stale = false
            refresh()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && stale && isResumed) {
            stale = false
            refresh()
        }
    }

    /** Menandai isi usang: layar yang sedang tampil dimuat ulang sekarang, yang tersembunyi dimuat saat ditampilkan. */
    fun markStale() {
        stale = true
        if (isResumed && !isHidden && view != null) {
            stale = false
            refresh()
        }
    }

    /** Memuat ulang sekarang juga, tersembunyi atau tidak (ketuk ulang tab aktif, internet tersambung lagi). */
    fun reloadNow() {
        if (isResumed && view != null) {
            stale = false
            refresh()
        } else {
            stale = true
        }
    }

    /** Dipanggil saat tombol kembali ditekan; kembalikan true bila layar sudah menanganinya (mis. naik satu folder). */
    open fun handleBack(): Boolean = false

    /** Bangun ulang isi layar. Dipanggil saat layar tampil dan setelah operasi selesai. */
    abstract fun refresh()

    /** Mengembalikan repo aktif, atau menampilkan petunjuk dan mengembalikan null. */
    protected fun needRepo(): RepoEntry? {
        val r = RepoStore.active()
        if (r == null) {
            content.removeAllViews()
            content.title("Belum ada repository aktif")
            content.label("Buka tab Repositori, lalu Clone, Init, atau Buka folder repository yang sudah ada.")
        }
        return r
    }

    protected fun <T> git(title: String, block: suspend () -> T, onDone: (T) -> Unit = {}) =
        exec(title, false, block, onDone)

    /** Seperti [git] tetapi tidak mencatat sukses ke log dan error hanya berupa toast. */
    protected fun <T> gitQuiet(title: String, block: suspend () -> T, onDone: (T) -> Unit = {}) =
        exec(title, true, block, onDone)

    private fun <T> exec(title: String, quiet: Boolean, block: suspend () -> T, onDone: (T) -> Unit) {
        val act = requireActivity() as MainActivity
        act.lifecycleScope.launch {
            act.setBusy(true)
            try {
                if (!quiet) ActivityLog.add("▶ $title")
                val result = block()
                if (!quiet) ActivityLog.add("✔ $title")
                if (isAdded && view != null) {
                    onDone(result)
                    // operasi yang mengubah repo / GitHub: tab lain ditandai usang dan dimuat saat ditampilkan
                    if (!quiet && affectsRepo) (activity as? MainActivity)?.markOthersDirty(this@BaseFragment)
                    // aksi yang mengembalikan OpResult menampilkan hasilnya lewat showResult()
                    if (!quiet && result !is OpResult) {
                        Dialogs.result(requireContext(), true, tx(title) + " " + tr("berhasil", "succeeded"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val msg = e.friendly()
                ActivityLog.add("✘ $title: $msg")
                if (isAdded && view != null) {
                    if (quiet) Dialogs.toast(requireContext(), msg)
                    else Dialogs.result(requireContext(), false, tx("$title gagal") + "\n\n" + msg)
                }
            } finally {
                act.setBusy(false)
            }
        }
    }

    /**
     * Mengecek apakah remote repo bisa dihubungi, lalu mewarnai [badge]: hijau bila terhubung, merah bila gagal
     * (mis. tanpa internet), abu-abu bila repo belum punya remote. Selama mengecek warnanya putih / hitam.
     */
    protected fun checkRemote(path: String, remote: String?, badge: Badge, failText: String? = null) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val url = GitRemote.remoteUrl(path, remote)
                if (url == null) {
                    badge.set(Badge.MUTED)
                    return@launch
                }
                val ok = GitRemote.reachable(url)
                if (ok) badge.set(Badge.OK)
                else if (failText != null) badge.set(Badge.FAIL, failText)
                else badge.set(Badge.FAIL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                badge.set(Badge.FAIL)
            }
        }
    }

    /** Jendela konfirmasi sebelum aksi eksekusi dijalankan. */
    protected fun sure(title: String, msg: String, ok: String = "Jalankan", go: () -> Unit) =
        Dialogs.confirm(ctx, title, msg, ok, go)

    protected fun showResult(res: OpResult) {
        ActivityLog.add((if (res.ok) "✔ " else "⚠ ") + res.message)
        if (res.ok) {
            Dialogs.result(ctx, true, res.message)
        } else {
            val extra = if (res.conflicts.isNotEmpty()) "\n\nFile:\n" + res.conflicts.joinToString("\n") { "• $it" } else ""
            Dialogs.result(ctx, false, res.message + extra)
        }
    }
}
