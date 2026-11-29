package com.furugit.app.github.releases

import android.net.Uri
import com.furugit.app.core.common.GitUserError
import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import com.furugit.app.github.contents.ContentsApi
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Rilis GitHub (daftar, buat, ubah, hapus, dan aset). Melempar GitUserError bila gagal. */
object ReleasesApi {
    const val PERM = "Contents: Read and write (PAT klasik: scope repo)"

    private fun asset(o: JSONObject) = ReleaseAsset(o.optLong("id"), o.optString("name"), o.optLong("size"), o.optInt("download_count"))

    private fun parse(o: JSONObject): Release {
        val aa = o.optJSONArray("assets") ?: JSONArray()
        return Release(
            id = o.getLong("id"),
            tag = o.optString("tag_name"),
            name = if (o.isNull("name")) "" else o.optString("name"),
            body = if (o.isNull("body")) "" else o.optString("body"),
            draft = o.optBoolean("draft"),
            prerelease = o.optBoolean("prerelease"),
            time = GhRest.parseTime(o.optString("published_at").ifBlank { o.optString("created_at") }),
            url = o.optString("html_url"),
            author = o.optJSONObject("author")?.optString("login") ?: "",
            assets = (0 until aa.length()).map { asset(aa.getJSONObject(it)) }
        )
    }

    suspend fun list(r: GhRepo, page: Int = 1, perPage: Int = 30): List<Release> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/releases?per_page=$perPage&page=$page", r.token, perm = PERM))
        return (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }

    suspend fun create(r: GhRepo, tag: String, target: String?, name: String, body: String, draft: Boolean, prerelease: Boolean, generateNotes: Boolean): Release {
        val o = JSONObject().put("tag_name", tag).put("draft", draft).put("prerelease", prerelease).put("generate_release_notes", generateNotes)
        if (!target.isNullOrBlank()) o.put("target_commitish", target)
        if (name.isNotBlank()) o.put("name", name)
        if (body.isNotBlank()) o.put("body", body)
        return parse(JSONObject(GhRest.call("POST", "${r.base}/releases", r.token, o.toString(), PERM)))
    }

    /** Hanya bidang yang non-null yang diubah. */
    suspend fun update(r: GhRepo, id: Long, name: String?, body: String?, draft: Boolean?, prerelease: Boolean?) {
        val o = JSONObject()
        if (name != null) o.put("name", name)
        if (body != null) o.put("body", body)
        if (draft != null) o.put("draft", draft)
        if (prerelease != null) o.put("prerelease", prerelease)
        GhRest.call("PATCH", "${r.base}/releases/$id", r.token, o.toString(), PERM)
    }

    suspend fun delete(r: GhRepo, id: Long) {
        GhRest.call("DELETE", "${r.base}/releases/$id", r.token, perm = PERM)
    }

    suspend fun deleteAsset(r: GhRepo, assetId: Long) {
        GhRest.call("DELETE", "${r.base}/releases/assets/$assetId", r.token, perm = PERM)
    }

    suspend fun downloadAsset(r: GhRepo, assetId: Long, dest: File) =
        ContentsApi.download(r, "${r.base}/releases/assets/$assetId", "application/octet-stream", dest)

    /** Mengunggah [file] sebagai aset rilis [releaseId] (isi dikirim apa adanya). */
    suspend fun uploadAsset(r: GhRepo, releaseId: Long, file: File, name: String, mime: String): ReleaseAsset = withContext(Dispatchers.IO) {
        val u = URL("https://uploads.github.com/repos/${r.owner}/${r.repo}/releases/$releaseId/assets?name=" + Uri.encode(name))
        val c = u.openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setFixedLengthStreamingMode(file.length())
            c.connectTimeout = 20000
            c.readTimeout = 120000
            c.setRequestProperty("User-Agent", "FuruGit")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            c.setRequestProperty("Authorization", "Bearer ${r.token}")
            c.setRequestProperty("Content-Type", mime)
            file.inputStream().use { ins ->
                c.outputStream.use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        ensureActive()
                        out.write(buf, 0, n)
                    }
                }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) GhRest.fail(code, text, PERM)
            asset(JSONObject(text))
        } catch (e: java.io.IOException) {
            throw GitUserError("Gagal mengunggah: " + (e.message ?: e.javaClass.simpleName))
        } finally {
            c.disconnect()
        }
    }
}
