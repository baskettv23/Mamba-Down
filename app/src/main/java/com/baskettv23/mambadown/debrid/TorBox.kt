package com.baskettv23.mambadown.debrid

import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.Http
import com.baskettv23.mambadown.core.HttpError
import com.baskettv23.mambadown.core.Settings
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

class TorBox(private val s: Settings) : Debrid {
    override val id = "torbox"
    override val name = "TorBox"
    override val linkUrl = "torbox.app/oauth/device"
    private val base = "https://api.torbox.app/v1/api"

    private fun key(): String = s.secret("torbox_key") ?: throw IllegalStateException("TorBox sin vincular")
    override fun isLinked() = !s.secret("torbox_key").isNullOrBlank()
    fun setKey(k: String) = s.setSecret("torbox_key", k.trim())
    override fun unlink() = s.setSecret("torbox_key", null)

    override suspend fun startLink(): DeviceCode {
        val o = Http.get("$base/user/auth/device/start?app=MambaDown")
        val d = o.optJSONObject("data") ?: o
        return DeviceCode(
            deviceCode = d.getString("device_code"),
            userCode = d.optString("code", d.optString("user_code")),
            url = d.optString("verification_url", "https://torbox.app/oauth/device"),
            interval = d.optInt("interval", 5).coerceAtLeast(3),
            expiresIn = d.optInt("expires_in", 600),
        )
    }

    override suspend fun pollLink(dc: DeviceCode): Boolean {
        val body = JSONObject().put("device_code", dc.deviceCode).toString()
            .toRequestBody("application/json".toMediaType())
        val o = try { Http.post("$base/user/auth/device/token", body) } catch (e: HttpError) {
            if (e.code in 400..428) return false else throw e
        }
        if (!o.optBoolean("success", true)) return false
        val token = when (val d = o.opt("data")) {
            is String -> d
            is JSONObject -> listOf("access_token", "token", "api_key", "apikey").map { d.optString(it) }.firstOrNull { it.isNotBlank() }
            else -> null
        }
        if (token.isNullOrBlank()) return false
        setKey(token)
        AppLog.i("AccountAuth", "torbox linked")
        return true
    }

    override suspend fun account(): String {
        val o = Http.get("$base/user/me", key())
        val d = o.optJSONObject("data") ?: JSONObject()
        val n = d.optString("email").ifBlank { d.optString("username") }.substringBefore('@')
        AppLog.i("AccountAuth", "torbox token check: ${if (n.isNotBlank()) "ok" else "?"}")
        return n
    }

    override suspend fun resolveMagnet(magnet: String, fileIdx: Int?, onStatus: (String) -> Unit): Resolved {
        val k = key()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("magnet", magnet).build()
        val c = Http.post("$base/torrents/createtorrent", body, k)
        if (!c.optBoolean("success", true)) throw IllegalStateException(c.optString("detail", "TorBox: error al añadir"))
        val cd = c.optJSONObject("data") ?: throw IllegalStateException(c.optString("detail", "TorBox: sin datos"))
        val tid = cd.optLong("torrent_id", cd.optLong("id", -1))
        if (tid < 0) throw IllegalStateException("TorBox: sin torrent_id")
        AppLog.i("TorBox", "torrent $tid creado")

        val started = System.currentTimeMillis()
        var info: JSONObject
        while (true) {
            val l = Http.get("$base/torrents/mylist?id=$tid&bypass_cache=true", k)
            info = l.optJSONObject("data") ?: throw IllegalStateException("TorBox: torrent no encontrado")
            if (info.optBoolean("download_present") || info.optBoolean("download_finished")) break
            val st = info.optString("download_state", "…")
            if (st.contains("error", true) || st.contains("failed", true)) throw IllegalStateException("TorBox: $st")
            onStatus("TorBox: $st ${(info.optDouble("progress", 0.0) * 100).toInt()}%")
            if (System.currentTimeMillis() - started > 45 * 60_000) throw IllegalStateException("TorBox: tiempo agotado")
            delay(5000)
        }
        val files = info.optJSONArray("files") ?: throw IllegalStateException("TorBox: sin archivos")
        val list = (0 until files.length()).map { files.getJSONObject(it) }
        val pick = list.firstOrNull { fileIdx != null && it.optInt("id", -1) == fileIdx && isVideo(it.optString("name")) }
            ?: list.filter { isVideo(it.optString("name")) }.maxByOrNull { it.optLong("size") }
            ?: list.maxByOrNull { it.optLong("size") }
            ?: throw IllegalStateException("TorBox: sin archivos")
        val fid = pick.optInt("id")
        val r = Http.get("$base/torrents/requestdl?token=${URLEncoder.encode(k, "UTF-8")}&torrent_id=$tid&file_id=$fid", k)
        val url = r.optString("data")
        if (url.isBlank()) throw IllegalStateException(r.optString("detail", "TorBox: sin enlace"))
        val name = pick.optString("short_name").ifBlank { pick.optString("name").substringAfterLast('/') }
        return Resolved(url, name, pick.optLong("size", -1))
    }

    override suspend fun unrestrict(url: String): Resolved? = null
}
