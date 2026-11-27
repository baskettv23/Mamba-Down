package com.baskettv23.mambadown.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.dl.Engine
import com.baskettv23.mambadown.meta.Stremio
import com.baskettv23.mambadown.meta.Title
import kotlinx.coroutines.launch
import java.net.URLDecoder

fun magnetName(m: String): String = try {
    Regex("[?&]dn=([^&]+)").find(m)?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
        ?: ("magnet " + (Regex("btih:([a-zA-Z0-9]+)").find(m)?.groupValues?.get(1)?.take(8) ?: ""))
} catch (e: Exception) { "magnet" }

fun urlName(u: String): String = try { URLDecoder.decode(Uri.parse(u).lastPathSegment ?: u, "UTF-8") } catch (e: Exception) { u }

fun addLink(raw: String, picker: ProviderPicker): Boolean {
    val l = raw.trim()
    return when {
        l.startsWith("magnet:") -> { picker.pick { p -> Engine.add(magnetName(l), l, p); toast(tr("Añadido a descargas", "Added to downloads")) }; true }
        l.startsWith("https://") -> {
            Engine.add(urlName(l), l, if (G.rd.isLinked()) "rd" else "direct")
            toast(tr("Añadido a descargas", "Added to downloads")); true
        }
        l.startsWith("http://") -> { toast(tr("Solo HTTPS: texto claro bloqueado", "HTTPS only: cleartext blocked")); false }
        else -> { toast(tr("Pega un magnet o una URL https", "Paste a magnet or an https URL")); false }
    }
}

@Composable
fun TitleRow(t: Title, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = t.poster, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(60.dp).height(90.dp).clip(RoundedCornerShape(8.dp)).background(C.Field),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, color = C.Text, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MonoLabel(listOf(t.year, if (t.type == "movie") tr("película", "movie") else tr("serie", "series")).filter { it.isNotBlank() }.joinToString(" · "), size = 12.sp, spacing = 1.sp)
            if (t.overview.isNotBlank()) Text(t.overview, color = C.Muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SearchScreen(open: (Title) -> Unit) {
    val cfg by G.settings.cfg.collectAsState()
    val secV by G.settings.secretsVersion.collectAsState()
    val jobs by Engine.jobs.collectAsState()
    val done = remember(jobs) { G.settings.doneCount }
    val pending by G.pendingLink.collectAsState()
    val hasTmdb = remember(secV) { G.tmdb() != null }
    val linked = remember(secV) { G.linked().isNotEmpty() }
    val scope = rememberCoroutineScope()
    val picker = rememberPicker()

    var q by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Title>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pending) { pending?.let { link = it; G.pendingLink.value = null } }

    fun search() {
        if (q.isBlank()) return
        scope.launch {
            loading = true; msg = null
            try {
                val tm = G.tmdb()
                results = when {
                    tm != null -> tm.search(q)
                    cfg.catalogUrl.isNotBlank() -> Stremio.catalogs(cfg.catalogUrl).filter { it.searchable }
                        .distinctBy { it.type }.flatMap { Stremio.catalog(cfg.catalogUrl, it, q) }
                    else -> { msg = tr("Añade una clave de TMDB o un add-on de catálogos en Ajustes", "Add a TMDB key or a catalog add-on in Settings"); emptyList() }
                }
                if (results.isEmpty() && msg == null) msg = tr("Sin resultados", "No results")
            } catch (e: Exception) {
                msg = e.message
            }
            loading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Header(tr("Buscar", "Search"), tr("Busca un título, pega un magnet o descarga un archivo en caché con tu cuenta debrid.", "Search a title, paste a magnet or download a cached file with your debrid account."))
            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                MonoLabel("$done ${tr("hechas", "done")}", size = 15.sp)
                MonoLabel("  ·  ", color = C.Line, size = 15.sp)
                MonoLabel(if (linked) tr("vinculada", "linked") else tr("sin vincular", "not linked"), color = if (linked) C.Green else C.Muted, size = 15.sp)
                MonoLabel("  ·  ", color = C.Line, size = 15.sp)
                MonoLabel("TMDB", color = if (hasTmdb) C.Green else C.Muted, size = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            Section(tr("Buscar algo", "Search something")) {
                Input(q, { q = it }, tr("Película o serie", "Movie or series"), onDone = { search() })
                Btn(tr("Buscar", "Search"), Icons.Outlined.Search, filled = true, enabled = !loading) { search() }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Orange, trackColor = C.Field)
                msg?.let { Text(it, color = C.Muted) }
            }
        }
        items(results, key = { "${it.type}-${it.tmdbId}-${it.imdbId}-${it.name}" }) { t -> TitleRow(t) { open(t) } }
        item {
            Section(tr("Pegar un enlace", "Paste a link")) {
                Input(link, { link = it }, tr("URL directa o magnet", "Direct URL or magnet"), singleLine = false)
                Btn(tr("Añadir descarga", "Add download"), Icons.Outlined.CloudDownload) { if (addLink(link, picker)) link = "" }
                Text(
                    tr("Las transferencias corren en un servicio en primer plano y sobreviven al cierre de la app. Los tokens siguen cifrados en el dispositivo.",
                        "Transfers run in a foreground service and survive closing the app. Tokens stay encrypted on the device."),
                    color = C.Muted, fontSize = 15.sp,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
