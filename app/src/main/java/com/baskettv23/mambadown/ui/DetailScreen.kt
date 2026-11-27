package com.baskettv23.mambadown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.dl.Engine
import com.baskettv23.mambadown.meta.Episode
import com.baskettv23.mambadown.meta.Stremio
import com.baskettv23.mambadown.meta.StreamItem
import com.baskettv23.mambadown.meta.Title
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(t: Title, back: () -> Unit) {
    val cfg by G.settings.cfg.collectAsState()
    val scope = rememberCoroutineScope()
    val picker = rememberPicker()
    var imdb by remember { mutableStateOf(t.imdbId) }
    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var season by remember { mutableStateOf<Int?>(null) }
    var episode by remember { mutableStateOf<Int?>(null) }
    var streams by remember { mutableStateOf<List<StreamItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    fun loadStreams(id: String) {
        if (cfg.streamUrl.isBlank()) {
            msg = tr("Configura un add-on de streams en Ajustes › Metadatos.", "Set up a stream add-on in Settings › Metadata."); return
        }
        scope.launch {
            loading = true; msg = null; streams = emptyList()
            try {
                streams = Stremio.streams(cfg.streamUrl, t.type, id)
                if (streams.isEmpty()) msg = tr("No hay streams para esto.", "No streams for this.")
            } catch (e: Exception) { msg = e.message }
            loading = false
        }
    }

    LaunchedEffect(t) {
        loading = true
        try {
            val tm = G.tmdb()
            if (imdb == null && tm != null && t.tmdbId != null) imdb = tm.imdbId(t)
            if (t.type == "series") {
                episodes = when {
                    cfg.catalogUrl.isNotBlank() && imdb != null -> try { Stremio.episodes(cfg.catalogUrl, imdb!!) } catch (e: Exception) { emptyList() }
                    else -> emptyList()
                }.ifEmpty { if (tm != null && t.tmdbId != null) tm.episodes(t) else emptyList() }
                season = episodes.firstOrNull()?.season
                if (episodes.isEmpty()) msg = tr("No se encontraron episodios.", "No episodes found.")
                loading = false
            } else {
                loading = false
                imdb?.let { loadStreams(it) } ?: run { msg = tr("No se encontró el ID de IMDb.", "IMDb ID not found.") }
            }
        } catch (e: Exception) { msg = e.message; loading = false }
    }

    fun download(s: StreamItem) {
        val kind = if (t.type == "series") "series" else "movie"
        val label = if (episode != null) "%s S%02dE%02d".format(t.name, season ?: 0, episode ?: 0) else t.name
        val magnet = s.magnet(label)
        if (magnet != null) {
            picker.pick { p ->
                Engine.add(t.name, magnet, p, kind, t.year, season, episode, s.fileIdx)
                toast(tr("Añadido a descargas", "Added to downloads"))
            }
        } else if (s.url != null) {
            Engine.add(t.name, s.url, "direct", kind, t.year, season, episode)
            toast(tr("Añadido a descargas", "Added to downloads"))
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            IconButton(onClick = back, modifier = Modifier.padding(start = 8.dp, top = 24.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = C.Text)
            }
            Row(Modifier.padding(horizontal = 20.dp)) {
                AsyncImage(
                    model = t.poster, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(110.dp).height(165.dp).clip(RoundedCornerShape(12.dp)).background(C.Field),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(t.name, color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    MonoLabel(listOfNotNull(t.year.ifBlank { null }, imdb).joinToString(" · "), size = 13.sp, spacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(t.overview, color = C.Muted, fontSize = 14.sp, maxLines = 7)
                }
            }
            if (t.type == "series" && episodes.isNotEmpty()) {
                val seasons = episodes.map { it.season }.distinct()
                Spacer(Modifier.height(16.dp))
                MonoLabel(tr("TEMPORADA", "SEASON"), modifier = Modifier.padding(horizontal = 20.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { s -> FilterChipMono("S%02d".format(s), s == season) { season = s; episode = null; streams = emptyList() } }
                }
                MonoLabel(tr("EPISODIO", "EPISODE"), modifier = Modifier.padding(horizontal = 20.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(episodes.filter { it.season == season }) { e ->
                        FilterChipMono("E%02d".format(e.episode), e.episode == episode) {
                            episode = e.episode
                            imdb?.let { loadStreams("$it:${e.season}:${e.episode}") }
                                ?: run { msg = tr("No se encontró el ID de IMDb.", "IMDb ID not found.") }
                        }
                    }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp), color = C.Orange, trackColor = C.Field)
            msg?.let { Text(it, color = C.Muted, modifier = Modifier.padding(20.dp)) }
        }
        items(streams) { s ->
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    MonoLabel(s.name, color = C.Orange, size = 13.sp, spacing = 1.sp)
                    Text(s.title, color = C.Text, fontSize = 13.sp, maxLines = 4)
                }
                IconButton(onClick = { download(s) }) { Icon(Icons.Outlined.CloudDownload, null, tint = C.Green) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
