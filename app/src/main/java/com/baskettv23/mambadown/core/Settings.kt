package com.baskettv23.mambadown.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

data class Cfg(
    val lang: String = "es",
    val catalogUrl: String = "",
    val streamUrl: String = "",
    val treeUri: String = "",
    val moviesDir: String = "Movies",
    val seriesDir: String = "Series",
    val parallel: Int = 3,
    val connections: Int = 8,
    val removeCompleted: Boolean = false,
    val wifiOnly: Boolean = false,
) {
    fun toJson(includeDevice: Boolean = true): JSONObject = JSONObject().apply {
        put("lang", lang); put("catalogUrl", catalogUrl); put("streamUrl", streamUrl)
        if (includeDevice) put("treeUri", treeUri)
        put("moviesDir", moviesDir); put("seriesDir", seriesDir); put("parallel", parallel); put("connections", connections)
        put("removeCompleted", removeCompleted); put("wifiOnly", wifiOnly)
    }

    companion object {
        fun fromJson(o: JSONObject, base: Cfg = Cfg()) = Cfg(
            lang = o.optString("lang", base.lang).ifBlank { base.lang },
            catalogUrl = o.optString("catalogUrl", base.catalogUrl),
            streamUrl = o.optString("streamUrl", base.streamUrl),
            treeUri = o.optString("treeUri", base.treeUri),
            moviesDir = o.optString("moviesDir", base.moviesDir).ifBlank { "Movies" },
            seriesDir = o.optString("seriesDir", base.seriesDir).ifBlank { "Series" },
            parallel = o.optInt("parallel", base.parallel).coerceIn(1, 4),
            connections = o.optInt("connections", base.connections).coerceIn(1, 16),
            removeCompleted = o.optBoolean("removeCompleted", base.removeCompleted),
            wifiOnly = o.optBoolean("wifiOnly", base.wifiOnly),
        )
    }
}

/** Ajustes normales (exportables) + secretos cifrados (nunca se exportan ni se respaldan). */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val s = ctx.getSharedPreferences("secure", Context.MODE_PRIVATE)

    private val _cfg = MutableStateFlow(load())
    val cfg: StateFlow<Cfg> = _cfg

    private val _secretsVersion = MutableStateFlow(0)
    val secretsVersion: StateFlow<Int> = _secretsVersion

    private fun load(): Cfg = try {
        Cfg.fromJson(JSONObject(p.getString("cfg", "{}") ?: "{}"))
    } catch (e: Exception) { Cfg() }

    fun update(f: (Cfg) -> Cfg) {
        val n = f(_cfg.value)
        _cfg.value = n
        p.edit().putString("cfg", n.toJson().toString()).apply()
    }

    var doneCount: Int
        get() = p.getInt("doneCount", 0)
        set(v) { p.edit().putInt("doneCount", v).apply() }

    fun secret(name: String): String? {
        val enc = s.getString(name, null) ?: return null
        return Crypto.decrypt(enc).also { AppLog.addSecret(it) }
    }

    fun setSecret(name: String, value: String?) {
        if (value.isNullOrBlank()) s.edit().remove(name).apply()
        else { AppLog.addSecret(value); s.edit().putString(name, Crypto.encrypt(value)).apply() }
        _secretsVersion.value++
    }

    fun primeSecrets() { s.all.keys.forEach { secret(it) } }
}
