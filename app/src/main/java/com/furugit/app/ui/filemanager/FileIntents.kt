package com.furugit.app.ui.filemanager

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.furugit.app.core.common.tr
import com.furugit.app.core.storage.FileOps
import com.furugit.app.ui.components.Dialogs
import java.io.File

/** Membuka / membagikan berkas lewat aplikasi lain (FileProvider). */
object FileIntents {
    private fun uri(ctx: Context, f: File) = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun open(ctx: Context, f: File) {
        try {
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri(ctx, f), FileOps.mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            Dialogs.toast(ctx, tr("Tidak ada aplikasi yang bisa membuka berkas ini.", "No app can open this file."))
        }
    }

    fun share(ctx: Context, f: File) {
        try {
            val i = Intent(Intent.ACTION_SEND)
                .setType(FileOps.mime(f))
                .putExtra(Intent.EXTRA_STREAM, uri(ctx, f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            Dialogs.toast(ctx, tr("Berkas tidak bisa dibagikan.", "The file cannot be shared."))
        }
    }
}
