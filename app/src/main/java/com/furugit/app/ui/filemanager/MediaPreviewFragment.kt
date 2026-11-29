package com.furugit.app.ui.filemanager

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.ExifInterface
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.furugit.app.MainActivity
import com.furugit.app.R
import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.fmtBytes
import com.furugit.app.core.common.friendly
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileKind
import com.furugit.app.core.storage.FileOps
import com.furugit.app.ui.components.BaseFragment
import com.furugit.app.ui.components.Dialogs
import com.furugit.app.ui.components.Fonts
import com.furugit.app.ui.components.FuruIconButton
import com.furugit.app.ui.components.MATCH
import com.furugit.app.ui.components.Pal
import com.furugit.app.ui.components.VideoTextureView
import com.furugit.app.ui.components.WRAP
import com.furugit.app.ui.components.ZoomImageView
import com.furugit.app.ui.components.button
import com.furugit.app.ui.components.card
import com.furugit.app.ui.components.dp
import com.furugit.app.ui.components.hint
import com.furugit.app.ui.components.hrow
import com.furugit.app.ui.components.label
import com.furugit.app.ui.components.space
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pratinjau gambar (zoom cubit), audio, dan video. Audio dan video diputar dengan MediaPlayer (disiapkan secara
 * asinkron seperti di FuruArc); video digambar di TextureView supaya tampil benar di dalam halaman yang bisa digulir.
 */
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

    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var ready = false
    private var built = false
    private var status: TextView? = null
    private var onTick: (() -> Unit)? = null

    /** Dibangun sekali saja: membangun ulang akan menghentikan pemutaran yang sedang berjalan. */
    override fun refresh() {
        if (built) return
        built = true
        content.removeAllViews()
        stopPlayback()
        val f = File(arguments?.getString("path") ?: "")
        if (!f.isFile) {
            content.hint(tr("Berkas tidak ditemukan.", "File not found."))
            return
        }
        content.label(f.name, 16f, bold = true)
        content.hint(f.absolutePath + "\n" + fmtBytes(f.length()))
        content.space(8)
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
        var info: TextView? = null
        content.card {
            addView(iv, LinearLayout.LayoutParams(MATCH, ctx.dp(420)))
            info = hint(tr("Memuat gambar…", "Loading image…"))
        }
        val act = requireActivity() as MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            act.setBusy(true)
            try {
                val loaded = withContext(Dispatchers.IO) { decode(f) }
                if (view == null) return@launch
                iv.setBitmap(loaded.first)
                info?.text = tr("Ukuran asli ", "Original size ") + loaded.second + " × " + loaded.third + " px · " + tr("cubit atau ketuk dua kali untuk zoom", "pinch or double-tap to zoom")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (view != null) info?.text = e.friendly()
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

    // ───────────── audio dan video ─────────────

    private fun audio(f: File) {
        content.card {
            status = hint(tr("Menyiapkan audio…", "Preparing audio…"))
            controls(this)
        }
        prepare(f, null, null)
    }

    private fun video(f: File) {
        val tv = VideoTextureView(ctx)
        content.card {
            val stage = FrameLayout(context)
            stage.setBackgroundColor(Color.BLACK)
            stage.addView(tv, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
            addView(stage, LinearLayout.LayoutParams(MATCH, context.dp(240)))
            status = hint(tr("Menyiapkan video…", "Preparing video…"))
            controls(this)
        }
        prepare(f, tv) { w, h -> tv.setVideoSize(w, h) }
    }

    /** Menyiapkan MediaPlayer secara asinkron; [tv] diisi untuk video. */
    private fun prepare(f: File, tv: TextureView?, onSize: ((Int, Int) -> Unit)?) {
        val p = MediaPlayer()
        player = p
        ready = false
        p.setOnPreparedListener {
            ready = true
            if (tv != null) it.seekTo(1)
            status?.text = tr("Siap diputar · ", "Ready · ") + fmtMs(it.duration)
            onTick?.invoke()
        }
        p.setOnCompletionListener { onTick?.invoke() }
        p.setOnErrorListener { _, what, extra ->
            ready = false
            status?.text = tr("Tidak bisa diputar (kode $what/$extra).", "Cannot be played (code $what/$extra).")
            true
        }
        p.setOnVideoSizeChangedListener { _, w, h -> onSize?.invoke(w, h) }
        try {
            p.setDataSource(f.absolutePath)
        } catch (e: Exception) {
            status?.text = tr("Berkas tidak bisa dibuka: ", "The file cannot be opened: ") + (e.message ?: e.javaClass.simpleName)
            return
        }
        if (tv == null) {
            p.prepareAsync()
            return
        }
        val begin = { st: SurfaceTexture ->
            val s = Surface(st)
            surface = s
            p.setSurface(s)
            p.prepareAsync()
        }
        if (tv.isAvailable) {
            begin(tv.surfaceTexture!!)
        } else {
            tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    begin(st)
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }
    }

    private fun fmtMs(ms: Int): String {
        val s = maxOf(ms, 0) / 1000
        return String.format("%d:%02d", s / 60, s % 60)
    }

    private fun playing(): Boolean = try {
        ready && player?.isPlaying == true
    } catch (e: Exception) {
        false
    }

    private fun pos(): Int = try {
        if (ready) player?.currentPosition ?: 0 else 0
    } catch (e: Exception) {
        0
    }

    private fun dur(): Int = try {
        if (ready) maxOf(player?.duration ?: 0, 0) else 0
    } catch (e: Exception) {
        0
    }

    /** Kontrol putar: waktu, bilah geser, Putar / Jeda, dan -10 / +10 detik. */
    private fun controls(box: LinearLayout) {
        val ctx = box.context
        val time = TextView(ctx)
        time.textSize = 14f
        time.typeface = Fonts.semibold(ctx)
        time.setTextColor(Pal.of(ctx).text)
        time.text = "0:00 / 0:00"
        box.addView(time, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(8) })
        val seek = SeekBar(ctx)
        box.addView(seek, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(8) })
        var dragging = false
        var playBtn: FuruIconButton? = null
        var shownPlaying: Boolean? = null
        fun update() {
            val d = dur()
            seek.max = maxOf(d, 1)
            if (!dragging) seek.progress = pos()
            time.text = fmtMs(pos()) + " / " + fmtMs(d)
            val pl = playing()
            if (shownPlaying != pl) {
                shownPlaying = pl
                playBtn?.setIconRes(if (pl) R.drawable.ic_pause else R.drawable.ic_play)
            }
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) time.text = fmtMs(progress) + " / " + fmtMs(dur())
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                dragging = true
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                dragging = false
                if (ready) player?.seekTo(seek.progress)
                update()
            }
        })
        val row = box.hrow {}
        val minus = row.button("−10 " + tr("dtk", "s"), true) {
            if (ready) player?.seekTo((pos() - 10000).coerceAtLeast(0))
            update()
        }
        val play = FuruIconButton(ctx, true)
        play.contentDescription = tr("Putar / Jeda", "Play / Pause")
        play.setIconRes(R.drawable.ic_play)
        play.setOnClickListener {
            val p = player
            if (!ready || p == null) {
                Dialogs.toast(ctx, tr("Masih disiapkan atau tidak bisa diputar.", "Still preparing, or it cannot be played."))
            } else {
                try {
                    if (p.isPlaying) p.pause() else p.start()
                } catch (e: Exception) {
                    status?.text = tr("Tidak bisa diputar.", "Cannot be played.")
                }
            }
            update()
        }
        playBtn = play
        row.addView(play, LinearLayout.LayoutParams(ctx.dp(72), ctx.dp(44)).apply { marginEnd = ctx.dp(8) })
        val plus = row.button("+10 " + tr("dtk", "s"), true) {
            if (ready) player?.seekTo((pos() + 10000).coerceAtMost(dur()))
            update()
        }
        (plus.layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        onTick = { update() }
        val t = object : Runnable {
            override fun run() {
                if (view == null) return
                update()
                handler.postDelayed(this, 400)
            }
        }
        ticker = t
        handler.post(t)
    }

    // ───────────── siklus hidup ─────────────

    private fun stopPlayback() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
        onTick = null
        ready = false
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        try {
            surface?.release()
        } catch (e: Exception) {
        }
        surface = null
    }

    private fun pauseNow() {
        try {
            if (playing()) player?.pause()
        } catch (e: Exception) {
        }
    }

    override fun onPause() {
        super.onPause()
        pauseNow()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) pauseNow()
    }

    override fun onDestroyView() {
        stopPlayback()
        built = false
        super.onDestroyView()
    }
}
