package com.furugit.app.github.contents

/** Satu isi folder repo di GitHub. [isDir] true untuk folder. */
class ContentItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val type: String,
    val size: Long,
    val sha: String,
    val htmlUrl: String
)

class CommitSummary(val sha: String, val message: String, val author: String, val time: Long, val url: String)

class RepoRefs(val branches: List<String>, val tags: List<String>)

/** Hasil pohon repo penuh; [truncated] true bila GitHub memotong daftar (repo sangat besar). */
class TreeResult(val items: List<ContentItem>, val truncated: Boolean)
