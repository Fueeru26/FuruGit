package com.furugit.app.github.actions

import com.furugit.app.core.common.GitUserError
import com.furugit.app.core.common.L
import com.furugit.app.core.network.Http
import com.furugit.app.github.auth.AuthStore
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Permintaan ke REST API GitHub (blocking; panggil dari Dispatchers.IO). */
fun Http.api(method: String, url: String, token: String, json: String? = null): Pair<Int, String> {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        setMethod(c, method)
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "FuruGit")
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        c.setRequestProperty("Authorization", "Bearer $token")
        if (method == "POST" || method == "PUT" || method == "PATCH" || (method == "DELETE" && json != null)) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write((json ?: "{}").toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        return code to text
    } finally {
        c.disconnect()
    }
}

/** Mengatur metode HTTP; PATCH ditolak sebagian implementasi sehingga dipaksa lewat field internal. */
private fun setMethod(c: HttpURLConnection, method: String) {
    try {
        c.requestMethod = method
    } catch (e: java.net.ProtocolException) {
        val f = HttpURLConnection::class.java.getDeclaredField("method")
        f.isAccessible = true
        f.set(c, method)
    }
}

/** Pemanggilan REST API GitHub yang dipakai bersama: penanganan error HTTP dan pengikutan pengalihan. */
object GhRest {

    private const val ACTIONS_PERM = "Actions: Read and write (PAT klasik: scope repo + workflow)"

    internal fun fail(code: Int, body: String, perm: String = ACTIONS_PERM): Nothing {
        var msg = try {
            JSONObject(body).optString("message")
        } catch (e: Exception) {
            ""
        }
        // detail validasi dari GitHub (mis. branch asal belum di-push)
        try {
            val errs = JSONObject(body).optJSONArray("errors")
            if (errs != null && errs.length() > 0) {
                val first = errs.get(0)
                val detail = if (first is JSONObject) first.optString("message").ifBlank { first.optString("code") } else first.toString()
                if (detail.isNotBlank()) msg = (msg + " (" + detail.trim() + ")").trim()
            }
        } catch (e: Exception) {
        }
        throw GitUserError(
            when (code) {
                401 -> "Token ditolak oleh GitHub (HTTP 401)."
                403 -> "GitHub menolak (HTTP 403). Token perlu izin " + perm + ". " + msg
                404 -> "Tidak ditemukan (HTTP 404). Periksa token punya akses ke repo ini. " + msg
                409, 422 -> "GitHub tidak bisa menjalankannya sekarang: $msg"
                else -> "GitHub membalas HTTP $code. $msg"
            }.trim()
        )
    }

    internal suspend fun call(method: String, url: String, token: String, json: String? = null, perm: String = ACTIONS_PERM): String =
        withContext(Dispatchers.IO) {
            val (code, body) = Http.api(method, url, token, json)
            if (code !in 200..299) fail(code, body, perm)
            body
        }

    /** Alamat repo GitHub dari URL remote + token akun. [feature] dan [perm] hanya dipakai pada pesan error. */
    fun repoFor(remoteUrl: String?, feature: String, perm: String): GhRepo {
        if (remoteUrl == null) throw GitUserError("Repository ini belum punya remote.")
        val m = Regex("""github\.com[/:]([^/]+)/([^/]+?)(?:\.git)?/?$""", RegexOption.IGNORE_CASE).find(remoteUrl.trim())
            ?: throw GitUserError("Fitur $feature hanya untuk repository di github.com.")
        val acc = AuthStore.accountFor(remoteUrl)
            ?: throw GitUserError("Belum ada akun GitHub. Tambahkan di Pengaturan › Pengaturan Github (token butuh izin $perm).")
        return GhRepo(m.groupValues[1], m.groupValues[2], acc.token)
    }

    /** Waktu ISO-8601 UTC dari GitHub (mis. 2026-11-28T10:00:00Z) ke milidetik; 0 bila tidak terbaca. */
    internal fun parseTime(s: String): Long = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    /** Membuka koneksi ke URL API dan mengikuti pengalihan (tanpa header Authorization ke host lain, seperti yang dituntut GitHub). */
    internal fun openFollow(r: GhRepo, url: String, accept: String = "application/vnd.github+json"): HttpURLConnection {
        var u = url
        var auth = true
        var hops = 0
        while (true) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000
            c.readTimeout = 60000
            c.setRequestProperty("User-Agent", "FuruGit")
            if (auth) {
                c.setRequestProperty("Accept", accept)
                c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                c.setRequestProperty("Authorization", "Bearer ${r.token}")
            }
            val code = c.responseCode
            if (code in 300..399 && hops < 5) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null) fail(code, "")
                u = loc
                auth = false
                hops++
                continue
            }
            if (code !in 200..299) {
                val body = c.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                c.disconnect()
                fail(code, body)
            }
            return c
        }
    }
}
