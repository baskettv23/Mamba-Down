package com.baskettv23.mambadown.dl

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.baskettv23.mambadown.core.Cfg

object Storage {
    fun clean(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(120)

    private fun subPath(cfg: Cfg, job: Job): List<String> {
        val yr = if (job.year.isNotBlank()) " (${job.year})" else ""
        return when (job.kind) {
            "series" -> listOfNotNull(cfg.seriesDir, clean(job.title) + yr, job.season?.let { "Season %02d".format(it) })
            "movie" -> listOf(cfg.moviesDir, clean(job.title) + yr)
            else -> emptyList()
        }.filter { it.isNotBlank() }
    }

    fun create(ctx: Context, cfg: Cfg, job: Job, fileName: String): Uri {
        val sub = subPath(cfg, job)
        val name = clean(fileName).ifBlank { "archivo" }
        if (cfg.treeUri.isNotBlank()) {
            var dir = DocumentFile.fromTreeUri(ctx, Uri.parse(cfg.treeUri))
                ?: throw IllegalStateException("Carpeta no disponible")
            if (!dir.canWrite()) throw IllegalStateException("Sin permiso para la carpeta elegida")
            for (s in sub) {
                dir = dir.findFile(s)?.takeIf { it.isDirectory } ?: dir.createDirectory(s)
                    ?: throw IllegalStateException("No se pudo crear $s")
            }
            dir.findFile(name)?.let { return it.uri }
            return dir.createFile("application/octet-stream", name)?.uri
                ?: throw IllegalStateException("No se pudo crear $name")
        }
        val rel = (listOf(Environment.DIRECTORY_DOWNLOADS, "MambaDown") + sub).joinToString("/") + "/"
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            ?: throw IllegalStateException("No se pudo crear el archivo en Descargas")
    }

    fun size(ctx: Context, uri: Uri): Long = try {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
    } catch (e: Exception) { 0L }

    fun finish(ctx: Context, uri: Uri) {
        if (uri.authority == MediaStore.AUTHORITY) {
            try {
                ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (_: Exception) {}
        }
    }

    fun delete(ctx: Context, uri: Uri) {
        try {
            if (uri.authority == MediaStore.AUTHORITY) ctx.contentResolver.delete(uri, null, null)
            else DocumentFile.fromSingleUri(ctx, uri)?.delete()
        } catch (_: Exception) {}
    }
}
