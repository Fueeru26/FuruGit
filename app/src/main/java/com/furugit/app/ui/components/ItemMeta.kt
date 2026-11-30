package com.furugit.app.ui.components

import android.content.Context
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import com.furugit.app.core.common.tr
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.issues.IssuesApi
import com.furugit.app.github.issues.MilestoneInfo

/**
 * Mengatur label, assignee, dan milestone sebuah issue atau PR. [runner] menjalankan pekerjaan jaringan (dengan indikator
 * sibuk dan penanganan error) lalu memanggil lambda kedua; [after] dipanggil setelah perubahan tersimpan.
 */
class ItemMeta(
    private val ctx: Context,
    private val g: GhRepo,
    private val runner: (suspend () -> Unit, () -> Unit) -> Unit,
    private val after: () -> Unit
) {
    /** Dialog pilih banyak dengan kotak centang. */
    private fun multiPick(title: String, options: List<String>, selected: Set<String>, onOk: (List<String>) -> Unit) {
        val boxes = ArrayList<CheckBox>()
        Dialogs.form(ctx, title, tr("Simpan", "Save"), { box ->
            val sv = ScrollView(ctx)
            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            for (o in options) {
                val c = CheckBox(ctx)
                c.text = o
                c.isChecked = o in selected
                col.addView(c)
                boxes.add(c)
            }
            sv.addView(col)
            box.addView(sv, LinearLayout.LayoutParams(MATCH, ctx.dp(320)))
        }) { onOk(boxes.filter { it.isChecked }.map { it.text.toString() }) }
    }

    fun labels(number: Int, current: List<String>) {
        var all: List<String> = emptyList()
        runner({ all = IssuesApi.labels(g).map { it.name } }) {
            if (all.isEmpty()) {
                Dialogs.info(ctx, "Label", tr("Repository ini belum punya label. Buat dulu di GitHub.", "This repository has no labels yet. Create some on GitHub first."))
            } else {
                multiPick("Label #$number", all, current.toSet()) { picked ->
                    runner({ IssuesApi.setLabels(g, number, picked) }) { after() }
                }
            }
        }
    }

    fun assignees(number: Int, current: List<String>) {
        var all: List<String> = emptyList()
        runner({ all = IssuesApi.assignable(g) }) {
            if (all.isEmpty()) {
                Dialogs.info(ctx, "Assignee", tr("Tidak ada pengguna yang bisa ditugaskan.", "No users can be assigned."))
            } else {
                multiPick("Assignee #$number", all, current.toSet()) { picked ->
                    runner({ IssuesApi.setAssignees(g, number, picked) }) { after() }
                }
            }
        }
    }

    fun milestone(number: Int) {
        var all: List<MilestoneInfo> = emptyList()
        runner({ all = IssuesApi.milestones(g) }) {
            val labels = listOf(tr("(tanpa milestone)", "(no milestone)")) + all.map { it.title } + listOf(tr("Milestone baru…", "New milestone…"))
            Dialogs.choose(ctx, "Milestone #$number", labels) { i ->
                when {
                    i == 0 -> runner({ IssuesApi.setMilestone(g, number, null) }) { after() }
                    i == labels.size - 1 -> Dialogs.prompt(ctx, tr("Milestone baru", "New milestone"), tr("Judul milestone", "Milestone title")) { t ->
                        if (t.isNotEmpty()) runner({
                            val m = IssuesApi.createMilestone(g, t)
                            IssuesApi.setMilestone(g, number, m.number)
                        }) { after() }
                    }
                    else -> runner({ IssuesApi.setMilestone(g, number, all[i - 1].number) }) { after() }
                }
            }
        }
    }
}
