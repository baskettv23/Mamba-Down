package com.baskettv23.mambadown.dl

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.Http
import com.baskettv23.mambadown.core.HttpError
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.debrid.Resolved
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import kotlinx.coroutines.Job as CJob

object Engine {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _jobs = MutableStateFlow<List<Job>>(emptyList())
    val jobs: StateFlow<List<Job>> = _jobs
    private val running = HashMap<String, CJob>()
    private val lock = Any()
    private val file get() = File(app.filesDir, "jobs.json")

    fun init(ctx: Context) {
        app = ctx.applicationContext
        _jobs.value = try {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { Job.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) { emptyList() }
    }

    private fun save() {
        try { file.writeText(JSONArray(_jobs.value.map { it.toJson() }).toString()) } catch (_: Exception) {}
    }

    fun get(id: String) = _jobs.value.firstOrNull { it.id == id }

    fun update(id: String, persist: Boolean = true, f: (Job) -> Job) {
        synchronized(lock) {
            _jobs.value = _jobs.value.map { if (it.id == id) f(it) else it }
            if (persist) save()
        }
    }

    fun add(
        title: String, source: String, provider: String, kind: String = "other",
        year: String = "", season: Int? = null, episode: Int? = null, fileIdx: Int? = null,
    ) {
        val j = Job(UUID.randomUUID().toString(), title, year, kind, season, episode, source, fileIdx, provider)
        synchronized(lock) { _jobs.value = listOf(j) + _jobs.value; save() }
        AppLog.i("Queue", "added ${provider} · $title")
        pump()
    }

    fun pause(id: String) {
        synchronized(lock) { running.remove(id)?.cancel() }
        update(id) { it.copy(state = St.PAUSED, status = "", speed = 0) }
        pump()
    }

    fun resume(id: String) {
        update(id) { it.copy(state = St.QUEUED, status = "", error = "") }
        pump()
    }

    fun remove(id: String, deleteFile: Boolean) {
        val j = get(id) ?: return
        synchronized(lock) {
            running.remove(id)?.cancel()
            _jobs.value = _jobs.value.filter { it.id != id }
            save()
        }
        if (deleteFile && j.outUri.isNotBlank() && j.state != St.DONE) Storage.delete(app, Uri.parse(j.outUri))
        pump()
    }

    fun clearFinished() {
        synchronized(lock) { _jobs.value = _jobs.value.filter { it.state != St.DONE }; save() }
    }

    /** Al arrancar: lo que quedó a medias pasa a interrumpido. */
    fun markInterruptedOnStart(): Int {
        var n = 0
        synchronized(lock) {
            _jobs.value = _jobs.value.map {
                if (it.state == St.RESOLVING || it.state == St.DOWNLOADING) { n++; it.copy(state = St.INTERRUPTED, speed = 0) } else it
            }
            save()
        }
        return n
    }

    fun rearmInterrupted(): Int {
        var n = 0
        synchronized(lock) {
            _jobs.value = _jobs.value.map { if (it.state == St.INTERRUPTED) { n++; it.copy(state = St.QUEUED) } else it }
            save()
        }
        if (n > 0) pump()
        return n
    }

    fun hasWork(): Boolean = synchronized(lock) { running.isNotEmpty() }

    private fun metered(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        return cm?.isActiveNetworkMetered ?: false
    }

    fun pump() {
        val cfg = G.settings.cfg.value
        synchronized(lock) {
            val queued = _jobs.value.filter { it.state == St.QUEUED && it.id !in running }.reversed()
            if (queued.isEmpty()) return@synchronized
            if (cfg.wifiOnly && metered()) {
                queued.forEach { q -> _jobs.value = _jobs.value.map { if (it.id == q.id) it.copy(status = tr("Esperando Wi-Fi", "Waiting for Wi-Fi")) else it } }
                return@synchronized
            }
            val free = (cfg.parallel - running.size).coerceAtLeast(0)
            for (j in queued.take(free)) {
                running[j.id] = scope.launch {
                    try { run(j.id) } finally {
                        synchronized(lock) { running.remove(j.id) }
                        pump()
                    }
                }
            }
        }
        if (hasWork()) DownloadService.start(app)
    }

    private suspend fun resolve(job: Job, onStatus: (String) -> Unit): Resolved {
        val src = job.source
        return when {
            src.startsWith("magnet:") -> {
                val d = if (job.provider == "rd") G.rd else G.torbox
                d.resolveMagnet(src, job.fileIdx, onStatus)
            }
            job.provider == "rd" && G.rd.isLinked() -> G.rd.unrestrict(src) ?: Resolved(src, nameFromUrl(src), -1)
            else -> Resolved(src, nameFromUrl(src), -1)
        }
    }

    private fun nameFromUrl(u: String): String = try {
        URLDecoder.decode(Uri.parse(u).lastPathSegment ?: "archivo", "UTF-8")
    } catch (e: Exception) { "archivo" }

    private suspend fun run(id: String) {
        var job = get(id) ?: return
        update(id) { it.copy(state = St.RESOLVING, status = tr("Resolviendo…", "Resolving…"), error = "") }
        try {
            var usedCache = job.directUrl.isNotBlank()
            var res = if (usedCache) Resolved(job.directUrl, job.fileName, job.total)
            else resolve(job) { s -> update(id, false) { it.copy(status = s) } }.also { r -> update(id) { it.copy(directUrl = r.url) } }
            job = get(id) ?: return
            val cfg = G.settings.cfg.value
            val name = job.fileName.ifBlank { Storage.clean(res.fileName) }
            var uriStr = job.outUri
            if (uriStr.isBlank()) {
                uriStr = Storage.create(app, cfg, job, name).toString()
                update(id) { it.copy(outUri = uriStr, fileName = name) }
            }
            val uri = Uri.parse(uriStr)
            try {
                download(id, res, uri)
            } catch (e: HttpError) {
                if (usedCache && e.code in 400..499) {
                    AppLog.w("Transfer", "link expired, re-resolving")
                    usedCache = false
                    res = resolve(job) { s -> update(id, false) { it.copy(status = s) } }
                    update(id) { it.copy(directUrl = res.url) }
                    download(id, res, uri)
                } else throw e
            }
            Storage.finish(app, uri)
            G.settings.doneCount = G.settings.doneCount + 1
            AppLog.i("Transfer", "done ${name}")
            if (cfg.removeCompleted) synchronized(lock) { _jobs.value = _jobs.value.filter { it.id != id }; save() }
            else update(id) { it.copy(state = St.DONE, status = "", speed = 0) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpError) {
            AppLog.e("Transfer", "${job.title}: ${e.message}")
            update(id) { it.copy(state = St.FAILED, error = "HTTP ${e.code}", status = "", speed = 0, directUrl = "") }
        } catch (e: IOException) {
            AppLog.w("Transfer", "${job.title}: interrupted (${e.message})")
            update(id) { it.copy(state = St.INTERRUPTED, error = e.message ?: "", status = "", speed = 0) }
        } catch (e: Exception) {
            AppLog.e("Transfer", "${job.title}: ${e.message}")
            update(id) { it.copy(state = St.FAILED, error = e.message ?: e.javaClass.simpleName, status = "", speed = 0) }
        }
    }

    private suspend fun download(id: String, res: Resolved, uri: Uri) {
        var have = Storage.size(app, uri)
        val rb = Http.req(res.url)
        if (have > 0) rb.header("Range", "bytes=$have-")
        val call = Http.client.newCall(rb.build())
        val ctxJob = currentCoroutineContext()[CJob]
        val h = ctxJob?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { resp ->
                if (resp.code == 416 && have > 0) return
                if (!resp.isSuccessful) throw HttpError(resp.code, "")
                val partial = resp.code == 206
                if (!partial) have = 0
                val body = resp.body ?: throw IOException("sin cuerpo")
                val len = body.contentLength()
                val total = if (len > 0) have + len else res.size
                update(id) { it.copy(state = St.DOWNLOADING, total = total, bytes = have, status = "") }
                val out = app.contentResolver.openOutputStream(uri, if (partial) "wa" else "wt")
                    ?: throw IOException("No se pudo abrir el archivo")
                out.use { o ->
                    val inp = body.byteStream()
                    val buf = ByteArray(256 * 1024)
                    var last = SystemClock.elapsedRealtime(); var lastBytes = have; var lastSave = last
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = inp.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        have += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - last >= 700) {
                            val sp = (have - lastBytes) * 1000 / (now - last)
                            last = now; lastBytes = have
                            val persist = now - lastSave > 5000
                            if (persist) lastSave = now
                            val b = have
                            update(id, persist) { it.copy(bytes = b, speed = sp) }
                        }
                    }
                }
                val b = have
                update(id) { it.copy(bytes = b, total = maxOf(it.total, b)) }
            }
        } finally {
            h?.dispose()
        }
    }
}
