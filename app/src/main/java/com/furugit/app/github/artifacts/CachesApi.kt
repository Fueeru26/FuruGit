package com.furugit.app.github.artifacts

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import org.json.JSONArray
import org.json.JSONObject

/** Cache GitHub Actions: pemakaian, daftar, dan hapus. */
object CachesApi {
    suspend fun usage(r: GhRepo): CacheUsage {
        val o = JSONObject(GhRest.call("GET", "${r.base}/actions/cache/usage", r.token))
        return CacheUsage(o.optInt("active_caches_count"), o.optLong("active_caches_size_in_bytes"))
    }

    suspend fun list(r: GhRepo, page: Int = 1, perPage: Int = 30): List<CacheInfo> {
        val url = "${r.base}/actions/caches?per_page=$perPage&page=$page&sort=last_accessed_at&direction=desc"
        val arr = JSONObject(GhRest.call("GET", url, r.token)).optJSONArray("actions_caches") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            CacheInfo(
                o.getLong("id"), o.optString("key"), o.optString("ref"), o.optLong("size_in_bytes"),
                GhRest.parseTime(o.optString("created_at")), GhRest.parseTime(o.optString("last_accessed_at"))
            )
        }
    }

    suspend fun delete(r: GhRepo, id: Long) {
        GhRest.call("DELETE", "${r.base}/actions/caches/$id", r.token)
    }

    /** Menghapus semua cache (maksimal 1000 per pemanggilan). Mengembalikan jumlah yang terhapus. */
    suspend fun deleteAll(r: GhRepo): Int {
        var n = 0
        while (n < 1000) {
            val batch = list(r, 1, 100)
            if (batch.isEmpty()) break
            for (c in batch) {
                delete(r, c.id)
                n++
            }
        }
        return n
    }
}
