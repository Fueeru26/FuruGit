package com.furugit.app.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.max

/** Diagram batang sederhana (mis. commit per minggu). */
class BarChartView(context: Context) : View(context) {
    private val pal = Pal.of(context)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var values: List<Int> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val max = maxOf(values.max(), 1)
        val gap = context.dpf(3f)
        val bw = (width - gap * (values.size - 1)) / values.size
        val r = context.dpf(2f)
        for ((i, v) in values.withIndex()) {
            val h = if (v == 0) context.dpf(2f) else (height - context.dpf(2f)) * v / max
            val l = i * (bw + gap)
            p.color = if (v == 0) pal.muted.withAlpha(60) else pal.accent
            canvas.drawRoundRect(RectF(l, height - h, l + bw, height.toFloat()), r, r, p)
        }
    }
}

/** Satu batang bertumpuk berwarna (mis. porsi bahasa); [parts] berisi warna dan bobotnya. */
class StackedBarView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var parts: List<Pair<Int, Float>> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val total = parts.sumOf { it.second.toDouble() }.toFloat()
        if (total <= 0f) return
        val r = context.dpf(6f)
        val clip = android.graphics.Path()
        clip.addRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, android.graphics.Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        var x = 0f
        for ((c, wgt) in parts) {
            p.color = c
            val w = width * wgt / total
            canvas.drawRect(x, 0f, x + w, height.toFloat(), p)
            x += w
        }
        canvas.restore()
    }
}
