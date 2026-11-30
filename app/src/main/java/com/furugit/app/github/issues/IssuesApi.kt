package com.furugit.app.github.issues

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import org.json.JSONArray
import org.json.JSONObject

/** Klien issue GitHub (REST API). Komentar juga dipakai oleh pull request. Melempar GitUserError bila gagal. */
object IssuesApi {
    const val PERM = "Issues: Read and write (PAT klasik: scope repo)"

    private fun parse(o: JSONObject): Issue {
        val labels = ArrayList<String>()
        val la = o.optJSONArray("labels")
        if (la != null) {
            for (i in 0 until la.length()) {
                val l = la.optJSONObject(i)
                if (l != null) labels.add(l.optString("name"))
            }
        }
        return Issue(
            number = o.getInt("number"),
            title = o.optString("title"),
            body = if (o.isNull("body")) "" else o.optString("body"),
            author = o.optJSONObject("user")?.optString("login") ?: "",
            state = o.optString("state"),
            comments = o.optInt("comments"),
            labels = labels,
            time = GhRest.parseTime(o.optString("created_at")),
            url = o.optString("html_url"),
            assignees = (o.optJSONArray("assignees") ?: JSONArray()).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("login") } },
            milestone = o.optJSONObject("milestone")?.optString("title") ?: ""
        )
    }

    /** [state]: open, closed, atau all. Pull request (yang ikut dikembalikan GitHub) disaring. */
    suspend fun list(r: GhRepo, state: String, page: Int = 1, perPage: Int = 30): IssuePage {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/issues?state=$state&per_page=$perPage&page=$page", r.token, perm = PERM))
        val items = ArrayList<Issue>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.has("pull_request")) items.add(parse(o))
        }
        return IssuePage(items, arr.length() >= perPage)
    }

    suspend fun hasOpen(r: GhRepo): Boolean = list(r, "open").items.isNotEmpty()

    suspend fun create(r: GhRepo, title: String, body: String): Issue {
        val o = JSONObject().put("title", title)
        if (body.isNotBlank()) o.put("body", body)
        return parse(JSONObject(GhRest.call("POST", "${r.base}/issues", r.token, o.toString(), PERM)))
    }

    suspend fun setState(r: GhRepo, number: Int, open: Boolean) {
        val o = JSONObject().put("state", if (open) "open" else "closed")
        GhRest.call("PATCH", "${r.base}/issues/$number", r.token, o.toString(), PERM)
    }

    suspend fun comments(r: GhRepo, number: Int): List<IssueComment> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/issues/$number/comments?per_page=30", r.token, perm = PERM))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            IssueComment(
                o.optJSONObject("user")?.optString("login") ?: "",
                if (o.isNull("body")) "" else o.optString("body"),
                GhRest.parseTime(o.optString("created_at"))
            )
        }
    }

    suspend fun addComment(r: GhRepo, number: Int, text: String) {
        GhRest.call("POST", "${r.base}/issues/$number/comments", r.token, JSONObject().put("body", text).toString(), PERM)
    }

    // ───────────── label, assignee, milestone (juga untuk pull request) ─────────────

    suspend fun labels(r: GhRepo): List<LabelInfo> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/labels?per_page=100", r.token, perm = PERM))
        return (0 until arr.length()).map { LabelInfo(arr.getJSONObject(it).optString("name"), arr.getJSONObject(it).optString("color")) }
    }

    suspend fun createLabel(r: GhRepo, name: String, color: String) {
        GhRest.call("POST", "${r.base}/labels", r.token, JSONObject().put("name", name).put("color", color.removePrefix("#")).toString(), PERM)
    }

    /** Mengganti seluruh label item dengan [labels]. */
    suspend fun setLabels(r: GhRepo, number: Int, labels: List<String>) {
        GhRest.call("PUT", "${r.base}/issues/$number/labels", r.token, JSONObject().put("labels", JSONArray(labels)).toString(), PERM)
    }

    suspend fun assignable(r: GhRepo): List<String> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/assignees?per_page=100", r.token, perm = PERM))
        return (0 until arr.length()).map { arr.getJSONObject(it).optString("login") }
    }

    /** Mengganti seluruh penerima tugas item dengan [logins]. */
    suspend fun setAssignees(r: GhRepo, number: Int, logins: List<String>) {
        GhRest.call("PATCH", "${r.base}/issues/$number", r.token, JSONObject().put("assignees", JSONArray(logins)).toString(), PERM)
    }

    suspend fun milestones(r: GhRepo): List<MilestoneInfo> {
        val arr = JSONArray(GhRest.call("GET", "${r.base}/milestones?state=open&per_page=100", r.token, perm = PERM))
        return (0 until arr.length()).map { MilestoneInfo(arr.getJSONObject(it).optInt("number"), arr.getJSONObject(it).optString("title")) }
    }

    suspend fun createMilestone(r: GhRepo, title: String): MilestoneInfo {
        val o = JSONObject(GhRest.call("POST", "${r.base}/milestones", r.token, JSONObject().put("title", title).toString(), PERM))
        return MilestoneInfo(o.optInt("number"), o.optString("title"))
    }

    /** [milestone] null melepas milestone. */
    suspend fun setMilestone(r: GhRepo, number: Int, milestone: Int?) {
        GhRest.call("PATCH", "${r.base}/issues/$number", r.token, JSONObject().put("milestone", milestone ?: JSONObject.NULL).toString(), PERM)
    }
}
