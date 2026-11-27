package com.baskettv23.mambadown.debrid

import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.Http
import com.baskettv23.mambadown.core.HttpError
import com.baskettv23.mambadown.core.Settings
import kotlinx.coroutines.delay
import okhttp3.FormBody
import org.json.JSONObject

class RealDebrid(private val s: Settings) : Debrid {
    override val id = "rd"
    override val name = "Real-Debrid"
    override val linkUrl = "real-debrid.com/device"
    private val oauth = "https://api.real-debrid.com/oauth/v2"
    private val api = "https://api.real-debrid.com/rest/1.0"
    private val openClientId = "X245A4XAIBGVM"
    private val grant = "http://oauth.net/grant_type/device/1.0"

    override fun isLinked() = !s.secret("rd_refresh").isNullOrBlank()

    override fun unlink() {
        listOf("rd_access", "rd_refresh", "rd_client_id", "rd_client_secret", "rd_expiry").forEach { s.setSecret(it, null) }
    }

    override suspend fun startLink(): DeviceCode {
        val o = Http.get("$oauth/device/code?client_id=$openClientId&new_credentials=yes")
        return DeviceCode(
            deviceCode = o.getString("device_code"),
            userCode = o.getString("user_code"),
            url = o.optString("verification_url", "https://real-debrid.com/device"),
            interval = o.optInt("interval", 5).coerceAtLeast(3),
            expiresIn = o.optInt("expires_in", 600),
        )
    }

    override suspend fun pollLink(dc: DeviceCode): Boolean {
        val cred = try {
            Http.get("$oauth/device/credentials?client_id=$openClientId&code=${dc.deviceCode}")
        } catch (e: HttpError) {
            if (e.code in 400..428) return false else throw e
        }
        val cid = cred.optString("client_id"); val sec = cred.optString("client_secret")
        if (cid.isBlank() || sec.isBlank()) return false
        val t = token(cid, sec, dc.deviceCode)
        s.setSecret("rd_client_id", cid)
        s.setSecret("rd_client_secret", sec)
        save(t)
        AppLog.i("AccountAuth", "real-debrid linked")
        return true
    }

    private suspend fun token(cid: String, sec: String, code: String): JSONObject =
        Http.post("$oauth/token", FormBody.Builder()
            .add("client_id", cid).add("client_secret", sec)
            .add("code", code).add("grant_type", grant).build())

    private fun save(t: JSONObject) {
        s.setSecret("rd_access", t.getString("access_token"))
        s.setSecret("rd_refresh", t.getString("refresh_token"))
        s.setSecret("rd_expiry", (System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000 - 60_000).toString())
    }

    private suspend fun access(): String {
        val exp = s.secret("rd_expiry")?.toLongOrNull() ?: 0
        val acc = s.secret("rd_access")
        if (acc != null && System.currentTimeMillis() < exp) return acc
        val cid = s.secret("rd_client_id"); val sec = s.secret("rd_client_secret"); val ref = s.secret("rd_refresh")
        if (cid == null || sec == null || ref == null) throw IllegalStateException("Real-Debrid sin vincular")
        save(token(cid, sec, ref))
        AppLog.i("AccountAuth", "real-debrid token refreshed")
        return s.secret("rd_access")!!
    }

    override suspend fun account(): String {
        val u = Http.get("$api/user", access())
        AppLog.i("AccountAuth", "real-debrid token check: ok")
        return u.optString("username")
    }

    override suspend fun resolveMagnet(magnet: String, fileIdx: Int?, onStatus: (String) -> Unit): Resolved {
        val a = access()
        val add = Http.post("$api/torrents/addMagnet", FormBody.Builder().add("magnet", magnet).build(), a)
        val tid = add.getString("id")
        AppLog.i("RealDebrid", "torrent $tid añadido")
        val started = System.currentTimeMillis()
        while (true) {
            val info = Http.get("$api/torrents/info/$tid", access())
            when (val st = info.optString("status")) {
                "waiting_files_selection" -> {
                    val files = info.optJSONArray("files")!!
                    val list = (0 until files.length()).map { files.getJSONObject(it) }
                    val pick = list.firstOrNull { fileIdx != null && it.optInt("id") == fileIdx + 1 && isVideo(it.optString("path")) }
                        ?: list.filter { isVideo(it.optString("path")) }.maxByOrNull { it.optLong("bytes") }
                        ?: list.maxByOrNull { it.optLong("bytes") }
                        ?: throw IllegalStateException("Real-Debrid: sin archivos")
                    Http.post("$api/torrents/selectFiles/$tid", FormBody.Builder().add("files", pick.optInt("id").toString()).build(), access())
                }
                "downloaded" -> {
                    val links = info.optJSONArray("links")
                    val link = links?.optString(0)?.takeIf { it.isNotBlank() } ?: throw IllegalStateException("Real-Debrid: sin enlaces")
                    return unrestrict(link) ?: throw IllegalStateException("Real-Debrid: no se pudo desbloquear")
                }
                "magnet_error", "error", "virus", "dead" -> throw IllegalStateException("Real-Debrid: $st")
                else -> onStatus("Real-Debrid: $st ${info.optInt("progress")}%")
            }
            if (System.currentTimeMillis() - started > 45 * 60_000) throw IllegalStateException("Real-Debrid: tiempo agotado")
            delay(4000)
        }
    }

    override suspend fun unrestrict(url: String): Resolved? {
        val o = Http.post("$api/unrestrict/link", FormBody.Builder().add("link", url).build(), access())
        val d = o.optString("download")
        if (d.isBlank()) return null
        return Resolved(d, o.optString("filename", "archivo"), o.optLong("filesize", -1))
    }
}
