package com.furugit.app.ui.blame

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.tr
import com.furugit.app.data.preferences.RepoStore
import com.furugit.app.git.history.BlameLine
import com.furugit.app.git.history.GitBlame
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.pageNav
import com.furugit.app.ui.components.space
import java.io.File

/** Blame: tiap baris file ditampilkan bersama commit dan penulis yang terakhir mengubahnya (isi seperti pada HEAD). */
class BlameFragment : BaseFragment() {
    companion object {
        fun of(relPath: String): BlameFragment {
            val f = BlameFragment()
            val b = Bundle()
            b.putString("path", relPath)
            f.arguments = b
            return f
        }

        /** Path relatif [f] di dalam repository aktif, atau null bila [f] bukan file di repo aktif. */
        fun relPath(f: File): String? {
            val r = RepoStore.active() ?: return null
            val root = File(r.path).canonicalPath
            val c = f.canonicalPath
            return if (c.startsWith("$root/") && !c.startsWith("$root/.git/")) c.removePrefix("$root/") else null
        }
    }

    private val pageSize = 50
    private var lines: List<BlameLine> = emptyList()
    private var page = 0

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        val path = arguments?.getString("path") ?: ""
        content.label(path, 14f, bold = true, mono = true)
        content.space(8)
        content.hint(
            tr(
                "Isi file seperti pada commit terakhir (HEAD); perubahan yang belum di-commit tidak ikut. Ketuk baris untuk detail commit.",
                "The file as of the latest commit (HEAD); uncommitted changes are not included. Tap a line for the commit details."
            )
        )
        val box = content.card { }
        gitQuiet("Blame", { GitRepository.use(r.path) { GitBlame.blame(it, path) } }) { list ->
            lines = list
            render(box)
        }
    }

    private fun render(box: LinearLayout) {
        box.removeAllViews()
        if (lines.isEmpty()) {
            box.hint(tr("File kosong.", "The file is empty."))
            return
        }
        val pal = Pal.of(ctx)
        val pages = maxOf(1, (lines.size + pageSize - 1) / pageSize)
        page = page.coerceIn(0, pages - 1)
        val from = page * pageSize
        val to = minOf(lines.size, from + pageSize)
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            render(box)
        }
        box.hint(tr("Baris ${from + 1}–$to dari ${lines.size}", "Lines ${from + 1}–$to of ${lines.size}"))
        for (i in from until to) {
            val l = lines[i]
            val newRun = i == 0 || lines[i - 1].id != l.id
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            val strip = View(ctx)
            strip.setBackgroundColor(Color.HSVToColor(floatArrayOf(((l.id.hashCode() and 0x7fffffff) % 360).toFloat(), 0.45f, 0.9f)))
            row.addView(strip, LinearLayout.LayoutParams(ctx.dp(4), MATCH).apply { marginEnd = ctx.dp(6) })
            val g = TextView(ctx)
            g.textSize = 10f
            g.typeface = Typeface.MONOSPACE
            g.setTextColor(pal.muted)
            g.text = if (newRun) l.shortId + "\n" + l.author.take(12) else ""
            row.addView(g, LinearLayout.LayoutParams(ctx.dp(88), WRAP))
            val n = TextView(ctx)
            n.textSize = 10f
            n.typeface = Typeface.MONOSPACE
            n.gravity = Gravity.END
            n.setTextColor(pal.muted)
            n.text = (l.index + 1).toString()
            row.addView(n, LinearLayout.LayoutParams(ctx.dp(34), WRAP).apply { marginEnd = ctx.dp(6) })
            val c = TextView(ctx)
            c.textSize = 11f
            c.typeface = Typeface.MONOSPACE
            c.setTextColor(pal.text)
            c.text = l.text
            row.addView(c, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.setOnClickListener {
                Dialogs.info(
                    ctx, l.shortId,
                    l.summary + "\n\n" + l.author + " · " + fmtTime(l.time) + "\n" + l.id + "\n\n" + tr("Baris ", "Line ") + (l.index + 1) + ": " + l.text
                )
            }
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (newRun) ctx.dp(8) else ctx.dp(1) })
        }
        if (pages > 1) box.pageNav(page, pages) { np ->
            page = np
            render(box)
        }
    }
}
