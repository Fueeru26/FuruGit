package com.furugit.app.github.pullrequests

data class PullRequest(
    val number: Int,
    val title: String,
    val body: String,
    val author: String,
    val state: String,
    val merged: Boolean,
    val draft: Boolean,
    val head: String,
    val base: String,
    val time: Long,
    val url: String,
    val labels: List<String> = emptyList(),
    val assignees: List<String> = emptyList(),
    val milestone: String = ""
) {
    val isOpen: Boolean get() = state == "open"
}

/** File yang berubah di sebuah PR; [patch] kosong untuk file biner atau diff terlalu besar. */
class PrFile(val name: String, val status: String, val additions: Int, val deletions: Int, val patch: String)

class PrReview(val author: String, val state: String, val body: String, val time: Long)
