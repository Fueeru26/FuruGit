package com.furugit.app.github.artifacts

data class Artifact(val id: Long, val name: String, val size: Long, val expired: Boolean)

/** Artefak di tingkat repository (semua run). */
class RepoArtifact(val id: Long, val name: String, val size: Long, val expired: Boolean, val created: Long, val runId: Long, val branch: String)

/** Satu cache GitHub Actions. */
class CacheInfo(val id: Long, val key: String, val ref: String, val size: Long, val created: Long, val lastAccessed: Long)

class CacheUsage(val count: Int, val bytes: Long)
