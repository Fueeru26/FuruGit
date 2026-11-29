package com.furugit.app.ui.components

import android.app.Dialog
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Menutup keyboard dan mengembalikan kolom teks ke tampilan biasa (tanpa fokus biru) saat layar di luar kolom
 * ditekan atau saat keyboard ditutup lewat tombol kembali.
 */
object Keyboard {
    /** Lepas fokus [f]: keyboard ditutup dan fokus dipindah ke [anchor] (bukan ke kolom teks lain). */
    fun release(f: View, anchor: View?) {
        val imm = f.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(f.windowToken, 0)
        if (anchor != null && anchor.isFocusableInTouchMode) anchor.requestFocus() else f.clearFocus()
    }

    /** Dipanggil untuk tiap sentuhan: sentuhan di luar kolom teks yang sedang fokus melepas fokusnya. */
    fun handleTouch(focus: View?, ev: MotionEvent, anchor: View?) {
        if (ev.actionMasked != MotionEvent.ACTION_DOWN) return
        val f = focus as? EditText ?: return
        val r = Rect()
        f.getGlobalVisibleRect(r)
        if (!r.contains(ev.rawX.toInt(), ev.rawY.toInt())) release(f, anchor)
    }

    /** Memasang perilaku yang sama pada jendela dialog [dlg]; [anchor] adalah tampilan akar dialog. */
    fun install(dlg: Dialog, anchor: View) {
        val w = dlg.window ?: return
        anchor.isFocusableInTouchMode = true
        anchor.isFocusable = true
        anchor.defaultFocusHighlightEnabled = false
        val cb = w.callback
        w.callback = object : Window.Callback by cb {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                handleTouch(dlg.currentFocus, event, anchor)
                return cb.dispatchTouchEvent(event)
            }
        }
        val decor = w.decorView
        var was = false
        decor.viewTreeObserver.addOnGlobalLayoutListener {
            val vis = ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            if (was && !vis) {
                val f = dlg.currentFocus
                if (f is EditText) release(f, anchor)
            }
            was = vis
        }
    }
}
