package com.furugit.app.github.workflows

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import org.json.JSONArray
import org.json.JSONObject

/** Satu workflow di GitHub; [state] "active" atau "disabled_manually" dan sejenisnya. */
class RemoteWorkflow(val id: Long, val name: String, val path: String, val state: String, val url: String) {
    val active: Boolean get() = state == "active"
    val file: String get() = path.substringAfterLast('/')
}

/** Daftar workflow di GitHub serta aktif / nonaktifkan. */
object WorkflowsApi {
    suspend fun list(r: GhRepo): List<RemoteWorkflow> {
        val arr = JSONObject(GhRest.call("GET", "${r.base}/actions/workflows?per_page=100", r.token)).optJSONArray("workflows") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RemoteWorkflow(o.getLong("id"), o.optString("name"), o.optString("path"), o.optString("state"), o.optString("html_url"))
        }
    }

    suspend fun setEnabled(r: GhRepo, id: Long, enable: Boolean) {
        GhRest.call("PUT", "${r.base}/actions/workflows/$id/" + (if (enable) "enable" else "disable"), r.token, "{}")
    }
}
