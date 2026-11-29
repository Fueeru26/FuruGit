package com.furugit.app.github.secrets

import com.furugit.app.github.actions.GhRepo
import com.furugit.app.github.actions.GhRest
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

class SecretInfo(val name: String, val updated: Long)

class VariableInfo(val name: String, val value: String, val updated: Long)

/** Secrets dan Variables GitHub Actions tingkat repository. Nilai secret tidak pernah bisa dibaca kembali dari GitHub. */
object SecretsApi {
    const val PERM_SECRETS = "Secrets: Read and write (PAT klasik: scope repo)"
    const val PERM_VARS = "Variables: Read and write (PAT klasik: scope repo)"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun listSecrets(r: GhRepo): List<SecretInfo> {
        val arr = JSONObject(GhRest.call("GET", "${r.base}/actions/secrets?per_page=100", r.token, perm = PERM_SECRETS)).optJSONArray("secrets") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            SecretInfo(o.optString("name"), GhRest.parseTime(o.optString("updated_at")))
        }
    }

    /** Membuat atau memperbarui secret [name] dengan nilai [value]. */
    suspend fun putSecret(r: GhRepo, name: String, value: String) {
        val key = JSONObject(GhRest.call("GET", "${r.base}/actions/secrets/public-key", r.token, perm = PERM_SECRETS))
        val body = JSONObject()
            .put("encrypted_value", SecretBox.seal(value, key.getString("key")))
            .put("key_id", key.getString("key_id"))
        GhRest.call("PUT", "${r.base}/actions/secrets/${enc(name)}", r.token, body.toString(), PERM_SECRETS)
    }

    suspend fun deleteSecret(r: GhRepo, name: String) {
        GhRest.call("DELETE", "${r.base}/actions/secrets/${enc(name)}", r.token, perm = PERM_SECRETS)
    }

    suspend fun listVariables(r: GhRepo): List<VariableInfo> {
        val arr = JSONObject(GhRest.call("GET", "${r.base}/actions/variables?per_page=30", r.token, perm = PERM_VARS)).optJSONArray("variables") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            VariableInfo(o.optString("name"), o.optString("value"), GhRest.parseTime(o.optString("updated_at")))
        }
    }

    suspend fun createVariable(r: GhRepo, name: String, value: String) {
        GhRest.call("POST", "${r.base}/actions/variables", r.token, JSONObject().put("name", name).put("value", value).toString(), PERM_VARS)
    }

    suspend fun updateVariable(r: GhRepo, name: String, value: String) {
        GhRest.call("PATCH", "${r.base}/actions/variables/${enc(name)}", r.token, JSONObject().put("name", name).put("value", value).toString(), PERM_VARS)
    }

    suspend fun deleteVariable(r: GhRepo, name: String) {
        GhRest.call("DELETE", "${r.base}/actions/variables/${enc(name)}", r.token, perm = PERM_VARS)
    }
}
