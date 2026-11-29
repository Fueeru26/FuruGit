package com.furugit.app.github.releases

class ReleaseAsset(val id: Long, val name: String, val size: Long, val downloads: Int)

class Release(
    val id: Long,
    val tag: String,
    val name: String,
    val body: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val time: Long,
    val url: String,
    val author: String,
    val assets: List<ReleaseAsset>
)
