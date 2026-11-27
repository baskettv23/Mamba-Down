package com.baskettv23.mambadown.meta

import com.baskettv23.mambadown.core.Http
import com.baskettv23.mambadown.core.I18n
import org.json.JSONObject
import java.net.URLEncoder

/** type: "movie" o "series" */
data class Title(
    val type: String,
    val name: String,
    val year: String = "",
    val poster: String? = null,
    val overview: String = "",
    val tmdbId: Int? = null,
    val imdbId: String? = null,
)

data class Episode(val season: Int, val episode: Int, val name: String)

data class StreamItem(
    val name: String,
    val title: String,
    val infoHash: String?,
    val fileIdx: Int?,
    val url: String?,
) {
    fun magnet(display: String): String? = infoHash?.let {
        "magnet:?xt=urn:btih:$it&dn=${URLEncoder.encode(display, "UTF-8")}"
    }
}

data class Catalog(val type: String, val id: String, val name: String, val searchable: Boolean)

class Tmdb(private val key: String) {
    private val base = "https://api.themoviedb.org/3"
    private fun lang() = if (I18n.lang.value == "en") "en-US" else "es-ES"
    private fun u(path: String, q: String = "") =
        "$base$path?api_key=$key&language=${lang()}" + if (q.isNotEmpty()) "&$q" else ""

    suspend fun validate(): Boolean = try { Http.get("$base/configuration?api_key=$key"); true } catch (e: Exception) { false }

    private fun parse(o: JSONObject, forced: String? = null): Title? {
        val mt = forced ?: o.optString("media_type")
        val type = when (mt) { "movie" -> "movie"; "tv" -> "series"; else -> return null }
        val name = o.optString(if (type == "movie") "title" else "name")
        val date = o.optString(if (type == "movie") "release_date" else "first_air_date")
        val p = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
        return Title(type, name, date.take(4), p?.let { "https://image.tmdb.org/t/p/w342$it" }, o.optString("overview"), o.optInt("id"))
    }

    suspend fun trending(type: String): List<Title> {
        val t = if (type == "movie") "movie" else "tv"
        val r = Http.get(u("/trending/$t/week")).optJSONArray("results") ?: return emptyList()
        return (0 until r.length()).mapNotNull { parse(r.getJSONObject(it), t) }
    }

    suspend fun search(q: String): List<Title> {
        val r = Http.get(u("/search/multi", "query=${URLEncoder.encode(q, "UTF-8")}")).optJSONArray("results") ?: return emptyList()
        return (0 until r.length()).mapNotNull { parse(r.getJSONObject(it)) }
    }

    suspend fun imdbId(t: Title): String? {
        val path = if (t.type == "movie") "movie" else "tv"
        return Http.get(u("/$path/${t.tmdbId}/external_ids")).optString("imdb_id").takeIf { it.startsWith("tt") }
    }

    suspend fun episodes(t: Title): List<Episode> {
        val d = Http.get(u("/tv/${t.tmdbId}"))
        val seasons = d.optJSONArray("seasons") ?: return emptyList()
        val out = mutableListOf<Episode>()
        for (i in 0 until seasons.length()) {
            val s = seasons.getJSONObject(i)
            val n = s.optInt("season_number")
            if (n == 0) continue
            val count = s.optInt("episode_count")
            for (e in 1..count) out += Episode(n, e, "")
        }
        return out
    }
}

object Stremio {
    fun norm(base: String) = base.trim().removeSuffix("/manifest.json").trimEnd('/')

    suspend fun catalogs(base: String): List<Catalog> {
        val m = Http.get("${norm(base)}/manifest.json")
        val c = m.optJSONArray("catalogs") ?: return emptyList()
        return (0 until c.length()).map { c.getJSONObject(it) }.map { o ->
            val extra = o.optJSONArray("extra")
            val searchable = (extra != null && (0 until extra.length()).any { extra.optJSONObject(it)?.optString("name") == "search" }) ||
                (o.optJSONArray("extraSupported")?.toString()?.contains("search") == true)
            Catalog(o.optString("type"), o.optString("id"), o.optString("name", o.optString("id")), searchable)
        }.filter { it.type == "movie" || it.type == "series" }
    }

    private fun metaTitle(o: JSONObject) = Title(
        type = o.optString("type", "movie"),
        name = o.optString("name"),
        year = o.optString("releaseInfo", o.optString("year")).take(4),
        poster = o.optString("poster").takeIf { it.startsWith("https") },
        overview = o.optString("description"),
        imdbId = o.optString("imdb_id").ifBlank { o.optString("id") }.takeIf { it.startsWith("tt") },
    )

    suspend fun catalog(base: String, cat: Catalog, search: String? = null): List<Title> {
        val extra = if (search != null) "/search=${URLEncoder.encode(search, "UTF-8")}" else ""
        val r = Http.get("${norm(base)}/catalog/${cat.type}/${cat.id}$extra.json").optJSONArray("metas") ?: return emptyList()
        return (0 until r.length()).map { metaTitle(r.getJSONObject(it)) }
    }

    suspend fun episodes(base: String, imdb: String): List<Episode> {
        val m = Http.get("${norm(base)}/meta/series/$imdb.json").optJSONObject("meta") ?: return emptyList()
        val v = m.optJSONArray("videos") ?: return emptyList()
        return (0 until v.length()).map { v.getJSONObject(it) }
            .map { Episode(it.optInt("season"), it.optInt("episode", it.optInt("number")), it.optString("name", it.optString("title"))) }
            .filter { it.season > 0 }
            .sortedWith(compareBy({ it.season }, { it.episode }))
    }

    suspend fun streams(base: String, type: String, id: String): List<StreamItem> {
        val r = Http.get("${norm(base)}/stream/$type/$id.json").optJSONArray("streams") ?: return emptyList()
        return (0 until r.length()).map { r.getJSONObject(it) }.mapNotNull { o ->
            val hash = o.optString("infoHash").takeIf { it.isNotBlank() }
            val url = o.optString("url").takeIf { it.startsWith("https") }
            if (hash == null && url == null) return@mapNotNull null
            StreamItem(
                name = o.optString("name").replace('\n', ' '),
                title = o.optString("title", o.optString("description")),
                infoHash = hash,
                fileIdx = if (o.has("fileIdx")) o.optInt("fileIdx") else null,
                url = url,
            )
        }
    }
}
