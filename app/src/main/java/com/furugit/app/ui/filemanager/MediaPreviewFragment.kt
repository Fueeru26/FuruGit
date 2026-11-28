package com.furugit.app.ui.filemanager

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.VideoView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.Fonts
import com.furugit.app.ui.components.FuruButton
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.ZoomImageView
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.label
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pratinjau gambar (zoom cubit), audio, dan video dengan kontrol putar sendiri. */
class MediaPreviewFragment : BaseFragment() {
    companion object {
        fun of(path: String): MediaPreviewFragment {
            val f = MediaPreviewFragment()
            val b = Bundle()
            b.putString("path", path)
            f.arguments = b
            return f
        }
    }

    private interface Ctl {
        fun play()
        fun pause()
        fun playing(): Boolean
        fun pos(): Int
        fun dur(): Int
        fun seek(ms: Int)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var player: MediaPlayer? = null
    private var video: VideoView? = null
    private var ctl: Ctl? = null

    override fun refresh() {
        content.removeAllViews()
        stopPlayback()
        val f = File(arguments?.getString("path") ?: "")
        if (!f.isFile) {
            content.hint(tr("Berkas tidak ditemukan.", "File not found."))
            return
        }
        content.label(f.name, 16f, bold = true)
        content.hint(f.absolutePath + "\n" + fmtBytes(f.length()))
        when (FileOps.kindOf(f)) {
            FileKind.IMAGE -> image(f)
            FileKind.AUDIO -> audio(f)
            FileKind.VIDEO -> video(f)
            else -> content.hint(tr("Jenis berkas ini tidak bisa dipratinjau.", "This file type cannot be previewed."))
        }
        content.hrow {
            button(tr("Buka dengan aplikasi lain", "Open with another app"), true) { FileIntents.open(ctx, f) }
            button(tr("Bagikan", "Share"), true) { FileIntents.share(ctx, f) }
        }
    }

    // ───────────── gambar ─────────────

    private fun image(f: File) {
        val iv = ZoomImageView(ctx)
        content.addView(iv, LinearLayout.LayoutParams(MATCH, ctx.dp(420)).apply { topMargin = ctx.dp(12) })
        val info = content.hint(tr("Memuat gambar…", "Loading image…"))
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val loaded = withContext(Dispatchers.IO) { decode(f) }
                if (view == null) return@launch
                iv.setBitmap(loaded.first)
                info.text = tr("Ukuran asli ", "Original size ") + loaded.second + " × " + loaded.third + " px · " + tr("cubit atau ketuk dua kali untuk zoom", "pinch or double-tap to zoom")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) info.text = e.friendly()
            } finally {
                act.setBusy(false)
            }
        }
    }

    private fun decode(f: File): Triple<Bitmap, Int, Int> {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) throw GitUserError(tr("Gambar tidak bisa dibaca.", "The image cannot be read."))
        var sample = 1
        while (w / sample > 2048 || h / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options()
        opts.inSampleSize = sample
        var bmp = BitmapFactory.decodeFile(f.absolutePath, opts) ?: throw GitUserError(tr("Gambar tidak bisa dibaca.", "The image cannot be read."))
        val degrees = try {
            when (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
        if (degrees != 0f) {
            val mx = Matrix()
            mx.postRotate(degrees)
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, mx, true)
        }
        return Triple(bmp, w, h)
    }

    // ───────────── audio ─────────────

    private fun audio(f: File) {
        val p = MediaPlayer()
        player = p
        try {
            p.setDataSource(f.absolutePath)
            p.prepare()
        } catch (e: Exception) {
            content.hint(tr("Audio tidak bisa diputar: ", "Audio cannot be played: ") + (e.message ?: e.javaClass.simpleName))
            return
        }
        val c = object : Ctl {
            override fun play() = p.start()
            override fun pause() = p.pause()
            override fun playing(): Boolean = try { p.isPlaying } catch (e: Exception) { false }
            override fun pos(): Int = try { p.currentPosition } catch (e: Exception) { 0 }
            override fun dur(): Int = try { maxOf(p.duration, 0) } catch (e: Exception) { 0 }
            override fun seek(ms: Int) = p.seekTo(ms)
        }
        ctl = c
        controls(c) { done -> p.setOnCompletionListener { done() } }
    }

    // ───────────── video ─────────────

    private fun video(f: File) {
        val vv = VideoView(ctx)
        video = vv
        content.addView(vv, LinearLayout.LayoutParams(MATCH, ctx.dp(240)).apply { topMargin = ctx.dp(12) })
        vv.setVideoPath(f.absolutePath)
        vv.setOnErrorListener { _, _, _ ->
            Dialogs.toast(ctx, tr("Video tidak bisa diputar.", "The video cannot be played."))
            true
        }
        val c = object : Ctl {
            override fun play() = vv.start()
            override fun pause() = vv.pause()
            override fun playing(): Boolean = vv.isPlaying
            override fun pos(): Int = vv.currentPosition
            override fun dur(): Int = maxOf(vv.duration, 0)
            override fun seek(ms: Int) = vv.seekTo(ms)
        }
        ctl = c
        controls(c) { done -> vv.setOnCompletionListener { done() } }
    }

    // ───────────── kontrol putar ─────────────

    private fun fmtMs(ms: Int): String {
        val s = ms / 1000
        return String.format("%d:%02d", s / 60, s % 60)
    }

    private fun controls(c: Ctl, onComplete: (() -> Unit) -> Unit) {
        content.card {
            val time = TextView(context)
            time.textSize = 14f
            time.typeface = Fonts.semibold(context)
            time.setTextColor(Pal.of(context).text)
            addView(time, LinearLayout.LayoutParams(MATCH, WRAP))
            val seek = SeekBar(context)
            addView(seek, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dp(8) })
            var dragging = false
            fun update() {
                val d = c.dur()
                seek.max = maxOf(d, 1)
                if (!dragging) seek.progress = c.pos()
                time.text = fmtMs(c.pos()) + " / " + fmtMs(d)
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) time.text = fmtMs(progress) + " / " + fmtMs(c.dur())
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {
                    dragging = true
                }

                override fun onStopTrackingTouch(sb: SeekBar?) {
                    dragging = false
                    c.seek(seek.progress)
                    update()
                }
            })
            var playBtn: FuruButton? = null
            fun label() {
                playBtn?.text = if (c.playing()) tr("Jeda", "Pause") else tr("Putar", "Play")
            }
            hrow {
                playBtn = button(tr("Putar", "Play")) {
                    if (c.playing()) c.pause() else c.play()
                    label()
                    update()
                }
                button("−10 " + tr("dtk", "s"), true) {
                    c.seek((c.pos() - 10000).coerceAtLeast(0))
                    update()
                }
                button("+10 " + tr("dtk", "s"), true) {
                    c.seek((c.pos() + 10000).coerceAtMost(maxOf(c.dur(), 0)))
                    update()
                }
            }
            onComplete {
                label()
                update()
            }
            val t = object : Runnable {
                override fun run() {
                    if (view == null) return
                    update()
                    label()
                    handler.postDelayed(this, 400)
                }
            }
            ticker = t
            handler.post(t)
        }
    }

    // ───────────── siklus hidup ─────────────

    private fun stopPlayback() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        try {
            video?.stopPlayback()
        } catch (e: Exception) {
        }
        video = null
        ctl = null
    }

    override fun onPause() {
        super.onPause()
        try {
            if (ctl?.playing() == true) ctl?.pause()
        } catch (e: Exception) {
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            try {
                if (ctl?.playing() == true) ctl?.pause()
            } catch (e: Exception) {
            }
        }
    }

    override fun onDestroyView() {
        stopPlayback()
        super.onDestroyView()
    }
}
