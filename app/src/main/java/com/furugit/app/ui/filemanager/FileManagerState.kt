package com.furugit.app.ui.filemanager

import com.furugit.app.core.storage.FileSort
import java.io.File

/** Status File Manager yang bertahan selama aplikasi hidup: folder terakhir, urutan, dan papan klip. */
object FileManagerState {
    var dir: File? = null
    var sort = FileSort.NAME
    var asc = true
    var showHidden = true
    var clipPaths: List<String> = emptyList()
    var clipCut = false

    /** Papan klip dari isi ZIP: berkas ZIP dan entri di dalamnya (sama dengan [clipPaths], hanya satu yang terisi). */
    var clipZip: String? = null
    var clipZipPaths: List<String> = emptyList()
}
