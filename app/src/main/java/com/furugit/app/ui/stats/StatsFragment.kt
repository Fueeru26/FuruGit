package com.furugit.app.ui.stats

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.fmtTime
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileOps
import com.furugit.app.git.branch.GitBranch
import com.furugit.app.git.remote.GitRemote
import com.furugit.app.git.repository.GitRepository
import com.furugit.app.git.repository.RepoEntry
import com.furugit.app.git.stash.GitStash
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.stats.StatsApi
import com.furugit.app.ui.components.BarChartView
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.StackedBarView
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.sectionLabel
import com.furugit.app.ui.components.space
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eclipse.jgit.revwalk.RevWalk

/** Statistik Repo: ringkasan, bahasa, kontributor, aktivitas commit, dan traffic dari GitHub, serta ukuran dan jumlah lokal. */
class StatsFragment : BaseFragment() {
    override val affectsRepo: Boolean get() = false

    private val langColors = intArrayOf(0xFF3178C6.toInt(), 0xFFF1E05A.toInt(), 0xFFE34C26.toInt(), 0xFF563D7C.toInt(), 0xFF3572A5.toInt(), 0xFF89E051.toInt(), 0xFFB07219.toInt(), 0xFFA97BFF.toInt())

    override fun refresh() {
        content.removeAllViews()
        val r = needRepo() ?: return
        content.label(r.name, 16f, bold = true)
        content.space(8)
        val sections = LinearLayout(ctx)
        sections.orientation = LinearLayout.VERTICAL
        content.addView(sections, LinearLayout.LayoutParams(MATCH, WRAP))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                local(r, sections)
                val g = try {
                    GhRest.repoFor(GitRemote.remoteUrl(r.path), tr("Statistik Repo", "Repo Stats"), "Metadata / Administration")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (view != null) sections.card { hint(tr("Statistik GitHub tidak tersedia: ", "GitHub stats are unavailable: ") + e.friendly()) }
                    return@launch
                }
                github(g, sections)
            } catch (e: CancellationException) {
                throw e
            } finally {
                act.setBusy(false)
            }
        }
    }

    private suspend fun local(r: RepoEntry, box: LinearLayout) {
        try {
            val data = withContext(Dispatchers.IO) {
                GitRepository.use(r.path) { g ->
                    var commits = 0
                    val head = g.repository.resolve("HEAD")
                    if (head != null) {
                        RevWalk(g.repository).use { w ->
                            w.markStart(w.parseCommit(head))
                            for (c in w) {
                                commits++
                                if (commits >= 100_000) break
                            }
                        }
                    }
                    val bs = GitBranch.branches(g)
                    listOf(commits, bs.count { !it.isRemote }, bs.count { it.isRemote }, g.repository.refDatabase.getRefsByPrefix("refs/tags/").size, GitStash.stashList(g).size)
                }
            }
            val gitSize = withContext(Dispatchers.IO) { FileOps.stats(File(r.path, ".git")).bytes }
            val files = withContext(Dispatchers.IO) { FileOps.stats(File(r.path)).files }
            if (view == null) return
            box.card {
                sectionLabel(tr("Di HP (lokal)", "On this phone (local)"))
                label(data[0].toString() + (if (data[0] >= 100_000) "+" else "") + " commit", 15f, bold = true)
                label(
                    tr("Branch lokal ", "Local branches ") + data[1] + " · " + tr("remote ", "remote ") + data[2] + " · tag " + data[3] + " · stash " + data[4],
                    13f
                )
                label(tr("Ukuran .git: ", ".git size: ") + fmtBytes(gitSize) + " · " + files + tr(" berkas di folder", " files in the folder"), 13f, dim = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (view != null) box.card { hint(tr("Statistik lokal gagal: ", "Local stats failed: ") + e.friendly()) }
        }
    }

    private suspend fun github(g: GhRepo, box: LinearLayout) {
        try {
            val o = StatsApi.overview(g)
            if (view == null) return
            box.card {
                sectionLabel(tr("Ringkasan GitHub", "GitHub overview"))
                if (o.description.isNotBlank()) label(o.description, 14f)
                label("★ " + o.stars + "   ⑂ " + o.forks + "   👁 " + o.watchers + "   " + tr("Issue terbuka ", "Open issues ") + o.openIssues, 15f, bold = true)
                label(o.visibility + (if (o.license.isNotBlank() && o.license != "NOASSERTION") " · " + o.license else "") + " · " + tr("branch utama ", "default branch ") + o.defaultBranch, 13f)
                label(tr("Dibuat ", "Created ") + fmtTime(o.created) + " · " + tr("push terakhir ", "last push ") + fmtTime(o.pushed), 13f, dim = true)
                label(tr("Ukuran repo ", "Repo size ") + fmtBytes(o.sizeKb * 1024) + (if (o.language.isNotBlank()) " · " + o.language else ""), 13f, dim = true)
                if (o.topics.isNotEmpty()) hint(o.topics.joinToString("  ") { "#$it" })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (view != null) box.card { hint(e.friendly()) }
            return
        }
        try {
            val langs = StatsApi.languages(g)
            if (view != null && langs.isNotEmpty()) {
                val total = langs.sumOf { it.bytes }.toFloat()
                box.card {
                    sectionLabel(tr("Bahasa", "Languages"))
                    val bar = StackedBarView(context)
                    bar.parts = langs.take(8).mapIndexed { i, l -> Pair(langColors[i % langColors.size], l.bytes.toFloat()) }
                    addView(bar, LinearLayout.LayoutParams(MATCH, context.dp(12)))
                    val tv = TextView(context)
                    val sb = SpannableStringBuilder()
                    for ((i, l) in langs.take(8).withIndex()) {
                        val s = sb.length
                        sb.append("●  ")
                        sb.setSpan(ForegroundColorSpan(langColors[i % langColors.size]), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.append(l.name).append("  ").append(String.format("%.1f", l.bytes / total * 100)).append("%  ·  ").append(fmtBytes(l.bytes)).append("\n")
                    }
                    tv.text = sb.trimEnd()
                    tv.textSize = 13f
                    tv.setTextColor(Pal.of(context).text)
                    addView(tv, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(10) })
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
        try {
            val cs = StatsApi.contributors(g)
            if (view != null && cs.isNotEmpty()) {
                box.card {
                    sectionLabel(tr("Kontributor teratas", "Top contributors"))
                    for (c in cs) label(c.login + " · " + c.commits + " commit", 14f)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
        try {
            val weeks = StatsApi.commitActivity(g)
            if (view != null) {
                box.card {
                    sectionLabel(tr("Aktivitas commit (26 minggu terakhir)", "Commit activity (last 26 weeks)"))
                    if (weeks == null) {
                        hint(tr("GitHub masih menghitung statistik ini; tarik ke bawah untuk memuat ulang nanti.", "GitHub is still computing this; pull down to reload later."))
                    } else {
                        val last = weeks.takeLast(26)
                        val chart = BarChartView(context)
                        chart.values = last
                        addView(chart, LinearLayout.LayoutParams(MATCH, context.dp(90)))
                        label(last.sum().toString() + tr(" commit · rata-rata ", " commits · average ") + String.format("%.1f", last.sum() / maxOf(last.size, 1).toFloat()) + tr(" per minggu", " per week"), 13f, dim = true)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
        }
        try {
            val t = StatsApi.traffic(g)
            if (view != null) {
                box.card {
                    sectionLabel(tr("Traffic 14 hari terakhir", "Traffic, last 14 days"))
                    label(tr("Dilihat ", "Views ") + t.views + " (" + t.uniqueViews + tr(" unik)", " unique)"), 14f)
                    label("Clone " + t.clones + " (" + t.uniqueClones + tr(" unik)", " unique)"), 14f)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (view != null) box.card { hint(tr("Traffic tidak tersedia (butuh akses tulis ke repo).", "Traffic is unavailable (it needs write access to the repository).")) }
        }
    }
}
