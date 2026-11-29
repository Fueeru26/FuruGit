package com.furugit.app.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Kotak centang bulat-persegi untuk mode pilih pada daftar; area sentuh 40dp. */
class SelectBoxView(context: Context) : View(context) {
    private val pal = Pal.of(context)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    var checked: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val s = context.dpf(24f)
        val l = (width - s) / 2f
        val t = (height - s) / 2f
        val rad = context.dpf(6f)
        val stroke = context.dpf(2.4f)
        if (checked) {
            p.style = Paint.Style.FILL
            p.color = pal.accent
            canvas.drawRoundRect(RectF(l, t, l + s, t + s), rad, rad, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = context.dpf(2.6f)
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = pal.onAccent
            canvas.drawLine(l + s * 0.24f, t + s * 0.52f, l + s * 0.43f, t + s * 0.72f, p)
            canvas.drawLine(l + s * 0.43f, t + s * 0.72f, l + s * 0.78f, t + s * 0.30f, p)
        } else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = stroke
            p.color = pal.muted
            val h = stroke / 2f
            canvas.drawRoundRect(RectF(l + h, t + h, l + s - h, t + s - h), rad, rad, p)
        }
    }
}
