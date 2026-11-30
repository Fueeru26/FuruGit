package com.furugit.app.github.stats

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import org.json.JSONArray
import org.json.JSONObject

class RepoOverview(
    val description: String, val stars: Int, val forks: Int, val watchers: Int, val openIssues: Int, val sizeKb: Long,
    val language: String, val license: String, val visibility: String, val defaultBranch: String, val created: Long, val pushed: Long, val topics: List<String>
)

class LangShare(val name: String, val bytes: Long)

class Contributor(val login: String, val commits: Int)

class Traffic(val views: Int, val uniqueViews: Int, val clones: Int, val uniqueClones: Int)

/** Statistik repository GitHub (ringkasan, bahasa, kontributor, aktivitas commit, traffic). */
object StatsApi {
    suspend fun overview(r: GhRepo): RepoOverview {
        val o = JSONObject(GhRest.call("GET", r.base, r.token))
        val topics = o.optJSONArray("topics") ?: JSONArray()
        return RepoOverview(
            if (o.isNull("description")) "" else o.optString("description"),
            o.optInt("stargazers_count"), o.optInt("forks_count"), o.optInt("subscribers_count").takeIf { it > 0 } ?: o.optInt("watchers_count"),
            o.optInt("open_issues_count"), o.optLong("size"), if (o.isNull("language")) "" else o.optString("language"),
            o.optJSONObject("license")?.optString("spdx_id") ?: "", o.optString("visibility").ifBlank { if (o.optBoolean("private")) "private" else "public" },
            o.optString("default_branch"), GhRest.parseTime(o.optString("created_at")), GhRest.parseTime(o.optString("pushed_at")),
            (0 until topics.length()).map { topics.optString(it) }
        )
    }

    suspend fun languages(r: GhRepo): List<LangShare> {
        val o = JSONObject(GhRest.call("GET", "${r.base}/languages", r.token))
        val out = ArrayList<LangShare>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out.add(LangShare(k, o.optLong(k)))
        }
        return out.sortedByDescending { it.bytes }
    }

    suspend fun contributors(r: GhRepo): List<Contributor> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/contributors?per_page=10", r.token))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Contributor(o.optString("login"), o.optInt("contributions"))
        }
    }

    /** Jumlah commit per minggu (52 minggu terakhir); null bila GitHub masih menghitung (HTTP 202). */
    suspend fun commitActivity(r: GhRepo): List<Int>? {
        val body = GhRest.call("GET", "${r.base}/stats/commit_activity", r.token)
        if (body.isBlank() || !body.trimStart().startsWith("[")) return null
        val arr = JSONArray(body)
        return (0 until arr.length()).map { arr.getJSONObject(it).optInt("total") }
    }

    /** Traffic 14 hari terakhir; butuh akses tulis ke repo. */
    suspend fun traffic(r: GhRepo): Traffic {
        val v = JSONObject(GhRest.call("GET", "${r.base}/traffic/views", r.token))
        val c = JSONObject(GhRest.call("GET", "${r.base}/traffic/clones", r.token))
        return Traffic(v.optInt("count"), v.optInt("uniques"), c.optInt("count"), c.optInt("uniques"))
    }
}
