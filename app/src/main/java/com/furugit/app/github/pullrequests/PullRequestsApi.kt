package com.furugit.app.github.pullrequests

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import org.json.JSONArray
import org.json.JSONObject

/** Klien pull request GitHub (REST API). Melempar GitUserError bila gagal. */
object PullRequestsApi {
    const val PERM = "Pull requests: Read and write (PAT klasik: scope repo)"

    private fun parse(o: JSONObject) = PullRequest(
        number = o.getInt("number"),
        title = o.optString("title"),
        body = if (o.isNull("body")) "" else o.optString("body"),
        author = o.optJSONObject("user")?.optString("login") ?: "",
        state = o.optString("state"),
        merged = o.optBoolean("merged") || !o.isNull("merged_at"),
        draft = o.optBoolean("draft"),
        head = o.optJSONObject("head")?.optString("ref") ?: "",
        base = o.optJSONObject("base")?.optString("ref") ?: "",
        time = GhRest.parseTime(o.optString("created_at")),
        url = o.optString("html_url"),
        labels = names(o.optJSONArray("labels"), "name"),
        assignees = names(o.optJSONArray("assignees"), "login"),
        milestone = o.optJSONObject("milestone")?.optString("title") ?: ""
    )

    private fun names(a: JSONArray?, key: String): List<String> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString(key) }
    }

    /** [state]: open, closed, atau all. */
    suspend fun list(r: GhRepo, state: String, page: Int = 1, perPage: Int = 30): List<PullRequest> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/pulls?state=$state&per_page=$perPage&page=$page", r.token, perm = PERM))
        return (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }

    suspend fun hasOpen(r: GhRepo): Boolean = list(r, "open", 1, 1).isNotEmpty()

    suspend fun create(r: GhRepo, title: String, body: String, head: String, base: String): PullRequest {
        val o = JSONObject().put("title", title).put("head", head).put("base", base)
        if (body.isNotBlank()) o.put("body", body)
        return parse(JSONObject(GhRest.call("POST", "${r.base}/pulls", r.token, o.toString(), PERM)))
    }

    suspend fun setState(r: GhRepo, number: Int, open: Boolean) {
        val o = JSONObject().put("state", if (open) "open" else "closed")
        GhRest.call("PATCH", "${r.base}/pulls/$number", r.token, o.toString(), PERM)
    }

    /** [method]: merge, squash, atau rebase. */
    suspend fun merge(r: GhRepo, number: Int, method: String) {
        val o = JSONObject().put("merge_method", method)
        GhRest.call("PUT", "${r.base}/pulls/$number/merge", r.token, o.toString(), PERM)
    }

    suspend fun files(r: GhRepo, number: Int): List<PrFile> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/pulls/$number/files?per_page=100", r.token, perm = PERM))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PrFile(o.optString("filename"), o.optString("status"), o.optInt("additions"), o.optInt("deletions"), if (o.isNull("patch")) "" else o.optString("patch"))
        }
    }

    suspend fun reviews(r: GhRepo, number: Int): List<PrReview> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/pulls/$number/reviews?per_page=50", r.token, perm = PERM))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PrReview(
                o.optJSONObject("user")?.optString("login") ?: "", o.optString("state"),
                if (o.isNull("body")) "" else o.optString("body"), GhRest.parseTime(o.optString("submitted_at"))
            )
        }
    }

    /** [event]: APPROVE, REQUEST_CHANGES, atau COMMENT. */
    suspend fun submitReview(r: GhRepo, number: Int, event: String, body: String) {
        val o = JSONObject().put("event", event)
        if (body.isNotBlank()) o.put("body", body)
        GhRest.call("POST", "${r.base}/pulls/$number/reviews", r.token, o.toString(), PERM)
    }
}
