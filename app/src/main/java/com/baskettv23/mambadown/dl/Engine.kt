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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.nio.ByteBuffer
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

    private class Seg(val start: Long, @Volatile var end: Long, @Volatile var pos: Long, var taken: Boolean = false) {
        val left get() = end - pos + 1
    }

    private fun encSegs(l: List<Seg>) = JSONArray(l.map { JSONArray(listOf(it.start, it.end, it.pos)) }).toString()

    private fun decSegs(s: String): MutableList<Seg> = try {
        val a = JSONArray(s)
        (0 until a.length()).map { val x = a.getJSONArray(it); Seg(x.getLong(0), x.getLong(1), x.getLong(2)) }.toMutableList()
    } catch (e: Exception) { mutableListOf() }

    private fun doneOf(l: List<Seg>) = l.sumOf { (minOf(it.pos, it.end + 1) - it.start).coerceAtLeast(0) }

    /** Pide 1 byte para saber el tamaño y si el servidor acepta rangos. -1 si no. */
    private suspend fun probe(url: String): Long = withContext(Dispatchers.IO) {
        Http.dl.newCall(Http.req(url).header("Range", "bytes=0-0").build()).execute().use { r ->
            if (r.code in 400..499) throw HttpError(r.code, "")
            if (r.code != 206) return@use -1L
            r.header("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull() ?: -1L
        }
    }

    private suspend fun download(id: String, res: Resolved, uri: Uri) {
        val conns = G.settings.cfg.value.connections
        if (conns > 1) {
            val total = probe(res.url)
            if (total > 8L * 1024 * 1024) {
                segmented(id, res.url, uri, total, conns)
                return
            }
        }
        single(id, res, uri)
    }

    private suspend fun segmented(id: String, url: String, uri: Uri, total: Long, conns: Int) = coroutineScope {
        val prev = get(id)
        var segs = if (prev != null && prev.total == total) decSegs(prev.segs) else mutableListOf()
        if (segs.isEmpty() || segs.maxOf { it.end } != total - 1) {
            app.contentResolver.openFileDescriptor(uri, "rwt")?.close()
            val part = total / conns
            segs = (0 until conns).map { i ->
                val st = i * part
                Seg(st, if (i == conns - 1) total - 1 else st + part - 1, st)
            }.toMutableList()
        }
        val lock = Any()
        update(id) { it.copy(state = St.DOWNLOADING, total = total, bytes = doneOf(segs), segs = encSegs(segs), status = "") }
        AppLog.i("Transfer", "segmented: $conns conexiones, ${fmt(total)}")

        val pfd = app.contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("No se pudo abrir el archivo")
        pfd.use {
            FileOutputStream(pfd.fileDescriptor).channel.use { ch ->
                fun next(): Seg? = synchronized(lock) {
                    segs.firstOrNull { !it.taken && it.left > 0 }?.also { it.taken = true } ?: run {
                        // roba la mitad del trozo más grande que queda
                        val big = segs.filter { it.taken && it.left > 4L * 1024 * 1024 }.maxByOrNull { it.left } ?: return@synchronized null
                        val mid = big.pos + big.left / 2
                        val n = Seg(mid, big.end, mid, true)
                        big.end = mid - 1
                        segs.add(n)
                        n
                    }
                }

                suspend fun fetch(sg: Seg) {
                    var tries = 0
                    while (sg.left > 0) {
                        currentCoroutineContext().ensureActive()
                        try {
                            val call = Http.dl.newCall(Http.req(url).header("Range", "bytes=${sg.pos}-${sg.end}").build())
                            val h = currentCoroutineContext()[CJob]?.invokeOnCompletion { call.cancel() }
                            try {
                                call.execute().use { resp ->
                                    if (resp.code != 206) throw if (resp.isSuccessful) IOException("El servidor no acepta rangos") else HttpError(resp.code, "")
                                    val inp = resp.body!!.byteStream()
                                    val buf = ByteArray(512 * 1024)
                                    while (sg.left > 0) {
                                        currentCoroutineContext().ensureActive()
                                        val n = inp.read(buf)
                                        if (n < 0) break
                                        val w = minOf(n.toLong(), sg.left).toInt()
                                        if (w <= 0) break
                                        val bb = ByteBuffer.wrap(buf, 0, w)
                                        var p = sg.pos
                                        while (bb.hasRemaining()) p += ch.write(bb, p)
                                        sg.pos += w
                                        tries = 0
                                    }
                                }
                            } finally { h?.dispose() }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: HttpError) {
                            throw e
                        } catch (e: IOException) {
                            if (++tries > 5) throw e
                            delay(1500L * tries)
                        }
                    }
                }

                val reporter = launch {
                    var lastB = doneOf(segs); var lastT = SystemClock.elapsedRealtime(); var lastSave = lastT
                    while (isActive) {
                        delay(700)
                        val now = SystemClock.elapsedRealtime()
                        val (b, enc) = synchronized(lock) { doneOf(segs) to encSegs(segs) }
                        val sp = (b - lastB) * 1000 / (now - lastT).coerceAtLeast(1)
                        lastB = b; lastT = now
                        val persist = now - lastSave > 4000
                        if (persist) lastSave = now
                        update(id, persist) { it.copy(bytes = minOf(b, total), speed = sp, segs = enc) }
                    }
                }
                try {
                    (1..conns).map { async(Dispatchers.IO) { while (true) { val sg = next() ?: break; fetch(sg) } } }.awaitAll()
                } finally {
                    reporter.cancel()
                    val enc = synchronized(lock) { encSegs(segs) }
                    val b = doneOf(segs)
                    update(id) { it.copy(bytes = minOf(b, total), segs = enc) }
                }
            }
        }
        update(id) { it.copy(bytes = total, segs = "") }
    }

    private fun fmt(b: Long) = "%.1f MB".format(b / 1048576.0)

    private suspend fun single(id: String, res: Resolved, uri: Uri) {
        var have = Storage.size(app, uri)
        val rb = Http.req(res.url)
        if (have > 0) rb.header("Range", "bytes=$have-")
        val call = Http.dl.newCall(rb.build())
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
                out.buffered(1024 * 1024).use { o ->
                    val inp = body.byteStream()
                    val buf = ByteArray(512 * 1024)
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
