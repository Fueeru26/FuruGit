package com.furugit.app.github.issues

data class Issue(
    val number: Int,
    val title: String,
    val body: String,
    val author: String,
    val state: String,
    val comments: Int,
    val labels: List<String>,
    val time: Long,
    val url: String,
    val assignees: List<String> = emptyList(),
    val milestone: String = ""
) {
    val isOpen: Boolean get() = state == "open"
}

data class IssueComment(val author: String, val body: String, val time: Long)

/** Satu halaman daftar issue; [more] true bila kemungkinan masih ada halaman berikutnya. */
data class IssuePage(val items: List<Issue>, val more: Boolean)

class LabelInfo(val name: String, val color: String)

class MilestoneInfo(val number: Int, val title: String)
