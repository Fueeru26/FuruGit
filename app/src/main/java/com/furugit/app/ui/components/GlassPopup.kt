package com.furugit.app.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

class PopupItem(val icon: Int, val label: String, val sub: String? = null, val onClick: () -> Unit)

/** Menu kecil bergaya kaca yang muncul di bawah tombol [anchor], dengan panah penunjuk ke tombolnya. */
object GlassPopup {
    private class Arrow(context: android.content.Context, private val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        override fun onDraw(canvas: Canvas) {
            p.color = color
            val path = Path()
            path.moveTo(0f, height.toFloat())
            path.lineTo(width / 2f, 0f)
            path.lineTo(width.toFloat(), height.toFloat())
            path.close()
            canvas.drawPath(path, p)
        }
    }

    fun show(anchor: View, items: List<PopupItem>, widthDp: Int = 220) {
        val ctx = anchor.context
        val pal = Pal.of(ctx)
        val width = ctx.dp(widthDp)
        val edge = ctx.dp(10)
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.clipChildren = false
        root.clipToPadding = false
        root.setPadding(edge, 0, edge, edge)
        val pw = PopupWindow(root, width + edge * 2, LinearLayout.LayoutParams.WRAP_CONTENT, true)
        pw.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pw.isOutsideTouchable = true

        // panah: rata tengah terhadap tombol; tepi kanan menu sejajar tepi kanan tombol + 12dp
        val rightGap = ctx.dp(12)
        val arrowCenter = edge + width - rightGap - anchor.width / 2
        val arrow = Arrow(ctx, pal.glassA or (0xFF shl 24))
        root.addView(arrow, LinearLayout.LayoutParams(ctx.dp(18), ctx.dp(9)).apply { marginStart = arrowCenter - ctx.dp(9) })

        val card = GlassCard(ctx, false)
        val inner = LinearLayout(ctx)
        inner.orientation = LinearLayout.VERTICAL
        inner.setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(8), ctx.dp(4))
        for ((i, item) in items.withIndex()) {
            if (i > 0) {
                val d = View(ctx)
                d.setBackgroundColor(pal.divider)
                inner.addView(d, LinearLayout.LayoutParams(MATCH, ctx.dp(1)).apply { marginStart = ctx.dp(8); marginEnd = ctx.dp(8) })
            }
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(ctx.dp(8), ctx.dp(12), ctx.dp(8), ctx.dp(12))
            val iv = ImageView(ctx)
            iv.setImageResource(item.icon)
            iv.imageTintList = ColorStateList.valueOf(pal.accent)
            row.addView(iv, LinearLayout.LayoutParams(ctx.dp(24), ctx.dp(24)))
            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            val tv = TextView(ctx)
            tv.text = item.label
            tv.textSize = 16f
            tv.typeface = Fonts.regular(ctx)
            tv.setTextColor(pal.text)
            col.addView(tv, LinearLayout.LayoutParams(MATCH, WRAP))
            if (!item.sub.isNullOrEmpty()) {
                val sv = TextView(ctx)
                sv.text = item.sub
                sv.textSize = 12f
                sv.maxLines = 2
                sv.typeface = Fonts.regular(ctx)
                sv.setTextColor(pal.muted)
                col.addView(sv, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = ctx.dp(14) })
            row.setOnClickListener {
                pw.dismiss()
                items[i].onClick()
            }
            inner.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        card.addView(inner, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
        pw.showAsDropDown(anchor, anchor.width - width - edge + rightGap, ctx.dp(2))
    }
}
