package com.furugit.app.github.contents

import android.net.Uri
import android.util.Base64
import com.furugit.app.core.common.GitUserError
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Isi repo di GitHub lewat REST API (Contents, Git Trees, Commits). Melempar GitUserError bila gagal. */
object ContentsApi {
    const val PERM = "Contents: Read and write (PAT klasik: scope repo)"
    private const val RAW = "application/vnd.github.raw+json"

    private fun enc(s: String) = Uri.encode(s, "/")

    private fun contentsUrl(r: GhRepo, ref: String, path: String): String {
        val p = if (path.isEmpty()) "" else "/" + enc(path)
        return r.base + "/contents" + p + "?ref=" + Uri.encode(ref)
    }

    suspend fun defaultBranch(r: GhRepo): String =
        JSONObject(GhRest.call("GET", r.base, r.token, perm = PERM)).optString("default_branch").ifBlank { "main" }

    suspend fun refs(r: GhRepo): RepoRefs {
        val b = JSONArray(GhRest.call("GET", r.base + "/branches?per_page=100", r.token, perm = PERM))
        val t = JSONArray(GhRest.call("GET", r.base + "/tags?per_page=100", r.token, perm = PERM))
        return RepoRefs(
            (0 until b.length()).map { b.getJSONObject(it).optString("name") },
            (0 until t.length()).map { t.getJSONObject(it).optString("name") }
        )
    }

    private fun item(o: JSONObject): ContentItem {
        val type = o.optString("type")
        return ContentItem(
            o.optString("name"), o.optString("path"), type == "dir", type, o.optLong("size"),
            o.optString("sha"), o.optString("html_url")
        )
    }

    suspend fun list(r: GhRepo, ref: String, path: String): List<ContentItem> {
        val body = GhRest.call("GET", contentsUrl(r, ref, path), r.token, perm = PERM)
        if (!body.trimStart().startsWith("[")) throw GitUserError("Ini bukan folder.")
        val arr = JSONArray(body)
        return (0 until arr.length()).map { item(arr.getJSONObject(it)) }
    }

    /** Seluruh pohon repo pada [ref] (untuk mencari di subfolder). */
    suspend fun tree(r: GhRepo, ref: String): TreeResult {
        val o = JSONObject(GhRest.call("GET", r.base + "/git/trees/" + enc(ref) + "?recursive=1", r.token, perm = PERM))
        val arr = o.optJSONArray("tree") ?: JSONArray()
        val out = ArrayList<ContentItem>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val path = e.optString("path")
            val dir = e.optString("type") == "tree"
            out.add(ContentItem(path.substringAfterLast('/'), path, dir, if (dir) "dir" else "file", e.optLong("size"), e.optString("sha"), ""))
        }
        return TreeResult(out, o.optBoolean("truncated"))
    }

    /** Riwayat commit; [path] kosong untuk seluruh repo. */
    suspend fun history(r: GhRepo, ref: String, path: String, n: Int = 30): List<CommitSummary> {
        val p = if (path.isEmpty()) "" else "&path=" + Uri.encode(path)
        val arr = JSONArray(GhRest.call("GET", r.base + "/commits?sha=" + Uri.encode(ref) + p + "&per_page=" + n, r.token, perm = PERM))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val c = o.optJSONObject("commit")
            val a = c?.optJSONObject("author")
            CommitSummary(
                o.optString("sha").take(7),
                (c?.optString("message") ?: "").lines().firstOrNull().orEmpty(),
                a?.optString("name") ?: "",
                GhRest.parseTime(a?.optString("date") ?: ""),
                o.optString("html_url")
            )
        }
    }

    internal suspend fun download(r: GhRepo, url: String, accept: String, dest: File) = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val part = File(dest.parentFile, dest.name + ".part")
        val c = GhRest.openFollow(r, url, accept)
        try {
            c.inputStream.use { ins ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        ensureActive()
                        out.write(buf, 0, n)
                    }
                }
            }
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) throw GitUserError("Gagal menyimpan " + dest.name)
        } catch (e: Throwable) {
            part.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    /** SHA blob file pada [ref] (dibutuhkan untuk mengubah file lewat Contents API). */
    suspend fun fileSha(r: GhRepo, ref: String, path: String): String =
        JSONObject(GhRest.call("GET", contentsUrl(r, ref, path), r.token, perm = PERM)).optString("sha")

    suspend fun downloadFile(r: GhRepo, ref: String, path: String, dest: File) = download(r, contentsUrl(r, ref, path), RAW, dest)

    suspend fun downloadZip(r: GhRepo, ref: String, dest: File) =
        download(r, r.base + "/zipball/" + enc(ref), "application/vnd.github+json", dest)

    /** Membuat atau mengubah file dengan satu commit di branch [ref]. [sha] wajib untuk mengubah. Mengembalikan sha baru. */
    suspend fun putFile(r: GhRepo, ref: String, path: String, message: String, bytes: ByteArray, sha: String?): String {
        val o = JSONObject().put("message", message).put("content", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("branch", ref)
        if (!sha.isNullOrEmpty()) o.put("sha", sha)
        val res = JSONObject(GhRest.call("PUT", r.base + "/contents/" + enc(path), r.token, o.toString(), PERM))
        return res.optJSONObject("content")?.optString("sha") ?: ""
    }

    suspend fun deleteFile(r: GhRepo, ref: String, path: String, sha: String, message: String) {
        val o = JSONObject().put("message", message).put("sha", sha).put("branch", ref)
        GhRest.call("DELETE", r.base + "/contents/" + enc(path), r.token, o.toString(), PERM)
    }
}
