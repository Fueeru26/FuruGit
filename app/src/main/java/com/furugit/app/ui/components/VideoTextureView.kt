package com.furugit.app.ui.components

import android.content.Context
import android.view.TextureView

/** TextureView yang menjaga rasio video di dalam ruang yang tersedia (tampil benar di dalam ScrollView dan halaman beranimasi). */
class VideoTextureView(context: Context) : TextureView(context) {
    private var vw = 0
    private var vh = 0

    fun setVideoSize(w: Int, h: Int) {
        if (w > 0 && h > 0 && (w != vw || h != vh)) {
            vw = w
            vh = h
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec)
        val maxH = MeasureSpec.getSize(heightMeasureSpec)
        if (vw == 0 || vh == 0) {
            setMeasuredDimension(maxW, maxH)
            return
        }
        val s = minOf(maxW.toFloat() / vw, maxH.toFloat() / vh)
        setMeasuredDimension((vw * s).toInt(), (vh * s).toInt())
    }
}
