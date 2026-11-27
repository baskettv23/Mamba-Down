package com.baskettv23.mambadown.dl

import org.json.JSONObject

object St {
    const val QUEUED = "queued"
    const val RESOLVING = "resolving"
    const val DOWNLOADING = "downloading"
    const val PAUSED = "paused"
    const val INTERRUPTED = "interrupted"
    const val DONE = "done"
    const val FAILED = "failed"
}

data class Job(
    val id: String,
    val title: String,
    val year: String = "",
    val kind: String = "other", // movie | series | other
    val season: Int? = null,
    val episode: Int? = null,
    val source: String,
    val fileIdx: Int? = null,
    val provider: String = "direct", // torbox | rd | direct
    val state: String = St.QUEUED,
    val status: String = "",
    val bytes: Long = 0,
    val total: Long = -1,
    val speed: Long = 0,
    val fileName: String = "",
    val outUri: String = "",
    val directUrl: String = "",
    val segs: String = "",
    val error: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val active get() = state == St.QUEUED || state == St.RESOLVING || state == St.DOWNLOADING
    val progress: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("title", title); put("year", year); put("kind", kind)
        season?.let { put("season", it) }; episode?.let { put("episode", it) }
        put("source", source); fileIdx?.let { put("fileIdx", it) }; put("provider", provider)
        put("state", state); put("status", status); put("bytes", bytes); put("total", total)
        put("fileName", fileName); put("outUri", outUri); put("directUrl", directUrl); put("segs", segs)
        put("error", error); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = Job(
            id = o.getString("id"), title = o.optString("title"), year = o.optString("year"),
            kind = o.optString("kind", "other"),
            season = if (o.has("season")) o.optInt("season") else null,
            episode = if (o.has("episode")) o.optInt("episode") else null,
            source = o.getString("source"),
            fileIdx = if (o.has("fileIdx")) o.optInt("fileIdx") else null,
            provider = o.optString("provider", "direct"), state = o.optString("state", St.QUEUED),
            status = o.optString("status"), bytes = o.optLong("bytes"), total = o.optLong("total", -1),
            fileName = o.optString("fileName"), outUri = o.optString("outUri"),
            directUrl = o.optString("directUrl"), segs = o.optString("segs"), error = o.optString("error"),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        )
    }
}
