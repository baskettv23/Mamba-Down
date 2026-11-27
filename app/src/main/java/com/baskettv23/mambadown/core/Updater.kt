package com.baskettv23.mambadown.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.core.content.FileProvider
import com.baskettv23.mambadown.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

object Updater {
    const val REPO = "baskettv23/Mamba-Down"

    data class Release(val version: String, val apkUrl: String, val shaUrl: String?)

    private fun cmp(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** Devuelve la versión nueva si hay una; null si estás al día. */
    suspend fun check(): Release? {
        val o = Http.get("https://api.github.com/repos/$REPO/releases/latest")
        val v = o.optString("tag_name").removePrefix("v")
        val assets = o.optJSONArray("assets") ?: return null
        val list = (0 until assets.length()).map { assets.getJSONObject(it) }
        val apk = list.firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val sha = list.firstOrNull { it.optString("name").endsWith(".sha256") }
        AppLog.i("Updater", "latest=$v current=${BuildConfig.VERSION_NAME}")
        return if (cmp(v, BuildConfig.VERSION_NAME) > 0)
            Release(v, apk.getString("browser_download_url"), sha?.optString("browser_download_url")) else null
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Suppress("DEPRECATION")
    private fun signers(pi: PackageInfo?): Set<String> =
        pi?.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.toSet() ?: emptySet()

    /** Descarga, verifica checksum y firma, y abre el instalador. */
    suspend fun install(ctx: Context, r: Release, onProgress: (Int) -> Unit) {
        val f = File(ctx.cacheDir, "update.apk")
        withContext(Dispatchers.IO) {
            Http.client.newCall(Http.req(r.apkUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw HttpError(resp.code, "")
                val body = resp.body!!
                val len = body.contentLength()
                val md = MessageDigest.getInstance("SHA-256")
                f.outputStream().use { o ->
                    val inp = body.byteStream(); val buf = ByteArray(64 * 1024); var got = 0L
                    while (true) {
                        val n = inp.read(buf); if (n < 0) break
                        o.write(buf, 0, n); md.update(buf, 0, n); got += n
                        if (len > 0) onProgress((got * 100 / len).toInt())
                    }
                }
                val hash = md.digest().joinToString("") { "%02x".format(it) }
                if (r.shaUrl != null) {
                    val expected = Http.text(Http.req(r.shaUrl).build()).trim().take(64).lowercase()
                    if (expected != hash) { f.delete(); throw IllegalStateException("Checksum no coincide") }
                    AppLog.i("Updater", "checksum ok")
                }
            }
        }
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val newSig = signers(pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES))
        @Suppress("DEPRECATION")
        val curSig = signers(pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES))
        if (newSig.isEmpty() || newSig != curSig) {
            f.delete()
            AppLog.w("Updater", "signature mismatch: installed build uses another key")
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$REPO/releases/latest")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw IllegalStateException(tr("Esta versión usa otra llave: desinstala e instala la nueva una sola vez desde Releases",
                "This build uses another key: uninstall and install the new one once from Releases"))
        }
        AppLog.i("Updater", "signature ok")
        if (!pm.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw IllegalStateException(tr("Permite instalar apps y vuelve a intentar", "Allow installing apps and try again"))
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
