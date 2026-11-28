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
    val url: String
) {
    val isOpen: Boolean get() = state == "open"
}
