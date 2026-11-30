package com.furugit.app.core.storage

import android.os.Environment
import android.webkit.MimeTypeMap
import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.L
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class FileKind { FOLDER, TEXT, IMAGE, AUDIO, VIDEO, ZIP, APK, OTHER }

enum class FileSort { NAME, SIZE, DATE, TYPE }

/** Cara menangani file tujuan yang sudah ada saat menempel. */
enum class Conflict { RENAME, OVERWRITE, SKIP }

/** Satu entri di dalam ZIP ([name] memakai "/" sebagai pemisah; folder berakhiran "/"). */
class ZipEntryInfo(val name: String, val isDir: Boolean, val size: Long, val time: Long)

/** Isi satu level di dalam ZIP: berkas atau folder (folder menghitung jumlah berkas dan total ukuran di bawahnya). */
class ZipChild(val name: String, val path: String, val isDir: Boolean, var size: Long, var time: Long, var count: Int)

/** Cara ganti nama massal. */
enum class RenameMode { REPLACE, PREFIX, SUFFIX, NUMBER, LOWER, UPPER }

/** Ukuran satu item (folder dihitung dengan seluruh isinya). */
class SizeEntry(val file: File, val size: Long, val isDir: Boolean)

class TreeStats(val files: Int, val folders: Int, val bytes: Long)

class PasteResult(val done: Int, val skipped: Int, val failed: List<String>)

/** Operasi berkas untuk File Manager. Semua fungsi memblokir: panggil dari thread IO. */
object FileOps {
    const val MAX_TEXT = 10L * 1024 * 1024
    const val MAX_EDIT = 5L * 1024 * 1024

    private val textExt = setOf(
        "txt", "md", "markdown", "json", "xml", "yml", "yaml", "kt", "kts", "java", "gradle", "properties", "gitignore",
        "gitattributes", "gitmodules", "html", "htm", "css", "js", "ts", "py", "sh", "bat", "csv", "tsv", "log", "ini",
        "toml", "cfg", "conf", "c", "h", "cpp", "hpp", "cs", "go", "rs", "sql", "srt", "tex", "rb", "php", "swift",
        "lua", "pro", "env", "editorconfig", "svg"
    )
    private val textNames = setOf("license", "readme", "makefile", "dockerfile", "gradlew", "changelog", "contributing", "notice")
    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
    private val audioExt = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus", "amr", "mid", "midi")
    private val videoExt = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")

    fun storageRoot(): File = Environment.getExternalStorageDirectory()

    fun isLink(f: File): Boolean = try {
        java.nio.file.Files.isSymbolicLink(f.toPath())
    } catch (e: Exception) {
        false
    }

    fun kindOf(f: File): FileKind {
        if (f.isDirectory) return FileKind.FOLDER
        val name = f.name.lowercase()
        val ext = name.substringAfterLast('.', "")
        return when {
            ext in imageExt -> FileKind.IMAGE
            ext in audioExt -> FileKind.AUDIO
            ext in videoExt -> FileKind.VIDEO
            ext == "zip" || ext == "jar" || ext == "rar" -> FileKind.ZIP
            ext == "apk" -> FileKind.APK
            ext in textExt || name in textNames -> FileKind.TEXT
            else -> FileKind.OTHER
        }
    }

    fun mime(f: File): String {
        if (kindOf(f) == FileKind.TEXT) return "text/plain"
        val ext = f.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** true bila 4 KB pertama berisi byte NUL (tanda berkas biner). */
    fun isBinary(f: File): Boolean = f.inputStream().use { ins ->
        val buf = ByteArray(4096)
        val n = ins.read(buf)
        var bin = false
        for (i in 0 until maxOf(n, 0)) if (buf[i].toInt() == 0) {
            bin = true
            break
        }
        bin
    }

    fun list(dir: File, showHidden: Boolean): List<File> =
        (dir.listFiles() ?: emptyArray()).filter { (showHidden || !it.name.startsWith(".")) && it.name != TrashBin.NAME }

    private class Meta(val f: File, val dir: Boolean, val size: Long, val mod: Long, val name: String, val ext: String)

    /** Folder selalu di atas; atribut dibaca sekali per berkas. */
    fun sorted(files: List<File>, key: FileSort, asc: Boolean): List<File> {
        val ms = files.map {
            val d = it.isDirectory
            Meta(it, d, if (d) 0L else it.length(), it.lastModified(), it.name.lowercase(), it.extension.lowercase())
        }
        val cmp: Comparator<Meta> = when (key) {
            FileSort.NAME -> compareBy<Meta> { it.name }
            FileSort.SIZE -> compareBy<Meta> { it.size }.thenBy { it.name }
            FileSort.DATE -> compareBy<Meta> { it.mod }.thenBy { it.name }
            FileSort.TYPE -> compareBy<Meta> { it.ext }.thenBy { it.name }
        }
        val c = if (asc) cmp else cmp.reversed()
        val dirs = ms.filter { it.dir }.sortedWith(c).map { it.f }
        val others = ms.filter { !it.dir }.sortedWith(c).map { it.f }
        return dirs + others
    }

    /** Mencari berkas / folder yang namanya memuat [query] (tanpa membedakan huruf besar kecil). */
    fun search(root: File, query: String, recursive: Boolean, showHidden: Boolean, cap: Int = 500): List<File> {
        val q = query.lowercase()
        val out = ArrayList<File>()
        fun walk(d: File) {
            val kids = d.listFiles() ?: return
            for (k in kids) {
                if (out.size >= cap) return
                if (!showHidden && k.name.startsWith(".")) continue
                if (k.name.lowercase().contains(q)) out.add(k)
                if (recursive && k.isDirectory && !isLink(k)) walk(k)
            }
        }
        walk(root)
        return out
    }

    fun stats(f: File): TreeStats {
        var files = 0
        var folders = 0
        var bytes = 0L
        fun walk(x: File) {
            if (x.isDirectory && !isLink(x)) {
                folders++
                x.listFiles()?.forEach { walk(it) }
            } else {
                files++
                bytes += x.length()
            }
        }
        walk(f)
        return TreeStats(files, if (f.isDirectory) folders - 1 else folders, bytes)
    }

    fun delete(f: File): Boolean {
        if (f.isDirectory && !isLink(f)) f.listFiles()?.forEach { delete(it) }
        return f.delete()
    }

    fun validName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && name.length <= 255

    /** File dengan nama [name] di [dir]; bila sudah ada, diberi akhiran " (1)", " (2)", dan seterusnya. */
    fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            f = File(dir, "$base ($i)$ext")
            if (!f.exists()) return f
            i++
        }
    }

    fun rename(f: File, newName: String): File {
        if (!validName(newName)) throw GitUserError("Nama tidak valid.")
        val target = File(f.parentFile, newName)
        if (target.exists()) throw GitUserError("Sudah ada berkas atau folder dengan nama itu.")
        if (!f.renameTo(target)) throw GitUserError("Gagal mengganti nama.")
        return target
    }

    fun createFolder(dir: File, name: String): File {
        if (!validName(name)) throw GitUserError("Nama tidak valid.")
        val f = File(dir, name)
        if (f.exists()) throw GitUserError("Sudah ada berkas atau folder dengan nama itu.")
        if (!f.mkdir()) throw GitUserError("Gagal membuat folder.")
        return f
    }

    fun createTextFile(dir: File, name: String): File {
        if (!validName(name)) throw GitUserError("Nama tidak valid.")
        val f = File(dir, name)
        if (f.exists()) throw GitUserError("Sudah ada berkas atau folder dengan nama itu.")
        if (!f.createNewFile()) throw GitUserError("Gagal membuat berkas.")
        return f
    }

    /** Menyalin ([cut] false) atau memindahkan ([cut] true) [sources] ke [dstDir]. */
    fun paste(sources: List<File>, dstDir: File, cut: Boolean, policy: Conflict): PasteResult {
        var done = 0
        var skipped = 0
        val failed = ArrayList<String>()
        val dstCanon = dstDir.canonicalFile
        for (src in sources) {
            try {
                if (!src.exists()) {
                    failed.add(src.name)
                    continue
                }
                val srcCanon = src.canonicalFile
                if (src.isDirectory && (dstCanon == srcCanon || dstCanon.path.startsWith(srcCanon.path + File.separator))) {
                    failed.add(src.name + " (folder tujuan ada di dalamnya)")
                    continue
                }
                if (cut && srcCanon.parentFile == dstCanon) {
                    skipped++
                    continue
                }
                var target = File(dstDir, src.name)
                if (target.exists()) {
                    val same = target.canonicalFile == srcCanon
                    if (same || policy == Conflict.RENAME) {
                        target = uniqueFile(dstDir, src.name)
                    } else if (policy == Conflict.SKIP) {
                        skipped++
                        continue
                    } else if (!delete(target)) {
                        failed.add(src.name)
                        continue
                    }
                }
                if (cut) {
                    if (!src.renameTo(target)) {
                        src.copyRecursively(target, overwrite = true)
                        if (!delete(src)) failed.add(src.name + " (salinan dibuat, asli tidak terhapus)")
                    }
                } else {
                    src.copyRecursively(target, overwrite = true)
                }
                done++
            } catch (e: Exception) {
                failed.add(src.name + ": " + (e.message ?: e.javaClass.simpleName))
            }
        }
        return PasteResult(done, skipped, failed)
    }

    fun zip(sources: List<File>, out: File) {
        val outCanon = out.canonicalFile
        ZipOutputStream(out.outputStream().buffered()).use { zos ->
            fun add(f: File, path: String) {
                if (f.canonicalFile == outCanon) return
                if (f.isDirectory) {
                    val entry = if (path.endsWith("/")) path else "$path/"
                    zos.putNextEntry(ZipEntry(entry))
                    zos.closeEntry()
                    f.listFiles()?.forEach { add(it, entry + it.name) }
                } else {
                    zos.putNextEntry(ZipEntry(path))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            for (s in sources) add(s, s.name)
        }
    }

    /** Mengekstrak [zip] ke [dest]; menolak entri yang keluar dari folder tujuan. Mengembalikan jumlah file. */
    fun unzip(zip: File, dest: File): Int {
        var n = 0
        dest.mkdirs()
        val destCanon = dest.canonicalFile
        ZipFile(zip).use { zf ->
            for (e in zf.entries().asSequence()) {
                val target = File(dest, e.name).canonicalFile
                if (target != destCanon && !target.path.startsWith(destCanon.path + File.separator)) {
                    throw GitUserError("Isi zip tidak aman (mencoba keluar dari folder tujuan).")
                }
                if (e.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    zf.getInputStream(e).use { ins -> target.outputStream().use { ins.copyTo(it) } }
                    n++
                }
            }
        }
        return n
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { String.format("%02x", it) }
    }

    // ───────────── isi ZIP tanpa mengekstrak ─────────────

    fun zipEntries(zip: File): List<ZipEntryInfo> = ZipFile(zip).use { zf ->
        zf.entries().asSequence().map { ZipEntryInfo(it.name, it.isDirectory, maxOf(it.size, 0L), it.time) }.toList()
    }

    /** Isi langsung folder [prefix] ("" untuk akar, "a/b/" untuk subfolder). */
    fun zipChildren(all: List<ZipEntryInfo>, prefix: String): List<ZipChild> {
        val map = LinkedHashMap<String, ZipChild>()
        for (e in all) {
            if (!e.name.startsWith(prefix) || e.name == prefix) continue
            val rest = e.name.substring(prefix.length)
            val seg = rest.substringBefore('/')
            if (seg.isEmpty()) continue
            val dir = rest.contains('/')
            val c = map.getOrPut(seg) { ZipChild(seg, prefix + seg + (if (dir) "/" else ""), dir, 0L, 0L, 0) }
            if (dir) {
                if (!e.isDir) {
                    c.count++
                    c.size += e.size
                }
                if (e.time > c.time) c.time = e.time
            } else {
                c.size = e.size
                c.time = e.time
            }
        }
        return map.values.toList()
    }

    private fun zipOwner(paths: List<String>, name: String): String? =
        paths.firstOrNull { p -> if (p.endsWith("/")) name.startsWith(p) else name == p }

    fun isRar(f: File): Boolean = f.extension.equals("rar", ignoreCase = true)

    /** Daftar entri arsip: ZIP / JAR / RAR. */
    fun archiveEntries(f: File): List<ZipEntryInfo> = if (isRar(f)) RarSupport.entries(f) else zipEntries(f)

    /** Mengekstrak entri [paths] dari arsip ZIP atau RAR ke [destDir]. Mengembalikan jumlah berkas. */
    fun archiveExtract(f: File, paths: List<String>, destDir: File, policy: Conflict): Int =
        if (isRar(f)) RarSupport.extract(f, paths, destDir, policy) else zipExtract(f, paths, destDir, policy)

    /** Mengekstrak seluruh arsip ZIP atau RAR ke [dest]. */
    fun extractAll(f: File, dest: File): Int = if (isRar(f)) RarSupport.extractAll(f, dest) else unzip(f, dest)

    /** Mengekstrak entri [paths] (berkas, atau folder berakhiran "/") dari [zip] ke [destDir]. Mengembalikan jumlah berkas. */
    fun zipExtract(zip: File, paths: List<String>, destDir: File, policy: Conflict): Int {
        val all = zipEntries(zip)
        return ZipFile(zip).use { zf ->
            extractGeneric(all, paths, destDir, policy) { name, out ->
                val e = zf.getEntry(name)
                if (e != null) zf.getInputStream(e).use { it.copyTo(out) }
            }
        }
    }

    /** Inti ekstraksi bersama: [write] menulis isi entri [name] ke aliran keluaran. */
    internal fun extractGeneric(
        all: List<ZipEntryInfo>,
        paths: List<String>,
        destDir: File,
        policy: Conflict,
        write: (String, java.io.OutputStream) -> Unit
    ): Int {
        destDir.mkdirs()
        val destCanon = destDir.canonicalFile
        val tops = HashMap<String, String>()
        for (p in paths) {
            val name = p.trimEnd('/').substringAfterLast('/')
            var final = name
            if (File(destDir, name).exists()) {
                when (policy) {
                    Conflict.RENAME -> final = uniqueFile(destDir, name).name
                    Conflict.OVERWRITE -> {}
                    Conflict.SKIP -> final = ""
                }
            }
            tops[p] = final
        }
        var n = 0
        for (e in all) {
            val owner = zipOwner(paths, e.name) ?: continue
            val final = tops[owner].orEmpty()
            if (final.isEmpty()) continue
            val clean = owner.trimEnd('/')
            val top = clean.substringAfterLast('/')
            val parent = clean.substringBeforeLast('/', "")
            val baseLen = if (parent.isEmpty()) 0 else parent.length + 1
            val rel = final + e.name.substring(baseLen).removePrefix(top)
            val target = File(destDir, rel).canonicalFile
            if (target != destCanon && !target.path.startsWith(destCanon.path + File.separator)) {
                throw GitUserError("Isi arsip tidak aman (mencoba keluar dari folder tujuan).")
            }
            if (e.isDir) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                target.outputStream().use { write(e.name, it) }
                n++
            }
        }
        return n
    }

    /** Menulis ulang [zip] tanpa entri [paths] (berkas, atau folder berakhiran "/"). Mengembalikan jumlah entri yang dibuang. */
    fun zipRemove(zip: File, paths: List<String>): Int {
        val tmp = File(zip.parentFile, zip.name + ".tmp")
        var removed = 0
        try {
            ZipFile(zip).use { zf ->
                ZipOutputStream(tmp.outputStream().buffered()).use { zos ->
                    for (e in zf.entries().asSequence()) {
                        if (zipOwner(paths, e.name) != null) {
                            removed++
                            continue
                        }
                        val ne = ZipEntry(e.name)
                        if (e.time > 0) ne.time = e.time
                        zos.putNextEntry(ne)
                        if (!e.isDirectory) zf.getInputStream(e).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            if (!zip.delete() || !tmp.renameTo(zip)) throw GitUserError("Gagal menyimpan ZIP.")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        return removed
    }

    // ───────────── ganti nama massal ─────────────

    /**
     * Rencana nama baru. REPLACE: ganti teks [a] dengan [b]; PREFIX / SUFFIX: tambah [a] di depan / sebelum ekstensi;
     * NUMBER: templat [a] dengan {n} (nomor mulai [b]), {name} (nama asli tanpa ekstensi), {ext}; LOWER / UPPER: huruf.
     */
    fun renamePlan(files: List<File>, mode: RenameMode, a: String, b: String): List<Pair<File, String>> {
        val start = b.trim().toIntOrNull() ?: 1
        val width = maxOf(2, (start + files.size - 1).toString().length)
        return files.mapIndexed { i, f ->
            val name = f.name
            val dot = name.lastIndexOf('.')
            val hasExt = dot > 0 && f.isFile
            val base = if (hasExt) name.substring(0, dot) else name
            val ext = if (hasExt) name.substring(dot) else ""
            val newName = when (mode) {
                RenameMode.REPLACE -> if (a.isEmpty()) name else name.replace(a, b)
                RenameMode.PREFIX -> a + name
                RenameMode.SUFFIX -> base + a + ext
                RenameMode.NUMBER -> {
                    val t = a.ifBlank { "{name}_{n}" }
                    val body = t.replace("{n}", (start + i).toString().padStart(width, '0')).replace("{name}", base)
                    if (t.contains("{ext}")) body.replace("{ext}", ext) else body + ext
                }
                RenameMode.LOWER -> name.lowercase()
                RenameMode.UPPER -> name.uppercase()
            }
            Pair(f, newName)
        }
    }

    /** Menjalankan [plan] (dua tahap supaya nama yang bertukar tidak bentrok). Mengembalikan jumlah yang diganti. */
    fun applyRename(plan: List<Pair<File, String>>): Int {
        val changes = plan.filter { it.first.name != it.second }
        val seen = HashSet<String>()
        val selected = plan.map { it.first.canonicalPath }.toSet()
        for ((f, n) in changes) {
            if (!validName(n)) throw GitUserError("Nama tidak valid: $n")
            val target = File(f.parentFile, n)
            if (!seen.add(target.absolutePath)) throw GitUserError("Dua item akan memakai nama yang sama: $n")
            if (target.exists() && target.canonicalPath !in selected) throw GitUserError("Sudah ada berkas atau folder bernama: $n")
        }
        val temps = ArrayList<Pair<File, String>>()
        for ((i, c) in changes.withIndex()) {
            val tmp = File(c.first.parentFile, ".fg_rename_" + i + "_" + System.nanoTime())
            if (!c.first.renameTo(tmp)) throw GitUserError("Gagal mengganti nama " + c.first.name)
            temps.add(Pair(tmp, c.second))
        }
        for ((tmp, n) in temps) if (!tmp.renameTo(File(tmp.parentFile, n))) throw GitUserError("Gagal mengganti nama menjadi $n")
        return changes.size
    }

    // ───────────── penganalisis penyimpanan ─────────────

    /** Isi langsung [dir] beserta ukurannya, terbesar dulu. */
    fun childSizes(dir: File): List<SizeEntry> =
        list(dir, true).map { SizeEntry(it, if (it.isDirectory) stats(it).bytes else it.length(), it.isDirectory) }.sortedByDescending { it.size }

    /** [n] berkas terbesar di seluruh pohon [dir]. */
    fun largestFiles(dir: File, n: Int = 50): List<SizeEntry> {
        val heap = java.util.PriorityQueue<SizeEntry>(compareBy { it.size })
        fun walk(d: File) {
            val kids = d.listFiles() ?: return
            for (k in kids) {
                if (k.name == TrashBin.NAME) continue
                if (k.isDirectory) {
                    if (!isLink(k)) walk(k)
                } else {
                    heap.add(SizeEntry(k, k.length(), false))
                    if (heap.size > n) heap.poll()
                }
            }
        }
        walk(dir)
        return heap.sortedByDescending { it.size }
    }
}
