package com.furugit.app.ui.components

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Dua panah atas-bawah; panah yang sesuai urutan saat ini berwarna [on], yang lain [off]. */
class SortArrowsDrawable(private val on: Int, private val off: Int, private val ascending: Boolean) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        p.strokeWidth = w * 0.10f
        val x1 = b.left + w * 0.30f
        val x2 = b.left + w * 0.70f
        val top = b.top + h * 0.12f
        val bot = b.top + h * 0.88f
        val head = w * 0.17f
        p.color = if (ascending) on else off
        canvas.drawLine(x1, top, x1, bot, p)
        canvas.drawLine(x1, top, x1 - head, top + head, p)
        canvas.drawLine(x1, top, x1 + head, top + head, p)
        p.color = if (!ascending) on else off
        canvas.drawLine(x2, top, x2, bot, p)
        canvas.drawLine(x2, bot, x2 - head, bot - head, p)
        canvas.drawLine(x2, bot, x2 + head, bot - head, p)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
