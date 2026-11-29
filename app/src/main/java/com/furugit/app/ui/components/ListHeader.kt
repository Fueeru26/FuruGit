package com.furugit.app.ui.components

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.furugit.app.R

/**
 * Baris di atas daftar: [text] di kiri (mis. "94 item"), lalu ikon menu mode pilih ([onMenu], dipanggil dengan
 * ikonnya sebagai jangkar pop-up) dan ikon pilih semua ([onAll]; berwarna aksen bila [allActive]).
 */
fun LinearLayout.selectionHeader(text: String, allActive: Boolean, onMenu: (View) -> Unit, onAll: () -> Unit) {
    val pal = Pal.of(context)
    val row = LinearLayout(context)
    row.orientation = LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    val tv = TextView(context)
    tv.text = text
    tv.textSize = 18f
    tv.typeface = Fonts.semibold(context)
    tv.setTextColor(pal.muted)
    row.addView(tv, LinearLayout.LayoutParams(0, WRAP, 1f))
    val menu = FuruIconButton(context)
    menu.setIconRes(R.drawable.ic_checklist)
    menu.setOnClickListener { onMenu(menu) }
    row.addView(menu, LinearLayout.LayoutParams(context.dp(46), context.dp(46)))
    val all = FuruIconButton(context)
    all.setIconRes(R.drawable.ic_grid)
    all.active = allActive
    all.setOnClickListener { onAll() }
    row.addView(all, LinearLayout.LayoutParams(context.dp(46), context.dp(46)).apply { marginStart = context.dp(8) })
    addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(8) })
}
