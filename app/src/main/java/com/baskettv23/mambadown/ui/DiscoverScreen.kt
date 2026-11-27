package com.baskettv23.mambadown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.meta.Catalog
import com.baskettv23.mambadown.meta.Stremio
import com.baskettv23.mambadown.meta.Title

@Composable
fun DiscoverScreen(open: (Title) -> Unit) {
    val cfg by G.settings.cfg.collectAsState()
    val secV by G.settings.secretsVersion.collectAsState()
    val hasTmdb = remember(secV) { G.tmdb() != null }
    var type by rememberSaveable { mutableStateOf("movie") }
    var catalogs by remember { mutableStateOf<List<Catalog>>(emptyList()) }
    var cat by remember { mutableStateOf<Catalog?>(null) }
    var items by remember { mutableStateOf<List<Title>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cfg.catalogUrl, hasTmdb) {
        catalogs = if (!hasTmdb && cfg.catalogUrl.isNotBlank()) try { Stremio.catalogs(cfg.catalogUrl) } catch (e: Exception) { msg = e.message; emptyList() } else emptyList()
        cat = null
    }
    LaunchedEffect(type, hasTmdb, catalogs, cat) {
        loading = true; msg = null
        try {
            val tm = G.tmdb()
            items = when {
                tm != null -> tm.trending(type)
                catalogs.isNotEmpty() -> {
                    val c = cat?.takeIf { it.type == type } ?: catalogs.firstOrNull { it.type == type }
                    if (c != null) Stremio.catalog(cfg.catalogUrl, c) else emptyList()
                }
                else -> { msg = tr("Añade una clave gratuita de TMDB o un add-on de catálogos en Ajustes para activar Descubrir.", "Add a free TMDB key or a catalog add-on in Settings to enable Discover."); emptyList() }
            }
        } catch (e: Exception) { msg = e.message; items = emptyList() }
        loading = false
    }

    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Header(tr("Descubrir", "Discover"), if (hasTmdb) tr("Tendencias de la semana en TMDB.", "This week's trends on TMDB.") else tr("Catálogos de tu add-on.", "Catalogs from your add-on."))
                Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(tr("Películas", "Movies"), type == "movie") { type = "movie"; cat = null }
                    Pill(tr("Series", "Series"), type == "series") { type = "series"; cat = null }
                }
                val forType = catalogs.filter { it.type == type }
                if (forType.size > 1) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(forType) { c -> FilterChipMono(c.name, (cat ?: forType.first()) == c) { cat = c } }
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp), color = C.Orange, trackColor = C.Field)
                msg?.let { Text(it, color = C.Muted, modifier = Modifier.padding(24.dp)) }
            }
        }
        items(items) { t ->
            Column(Modifier.padding(6.dp).clickable { open(t) }) {
                AsyncImage(
                    model = t.poster, contentDescription = t.name, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(C.Field),
                )
                Text(t.name, color = C.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                MonoLabel(t.year, size = 11.sp, spacing = 1.sp)
            }
        }
    }
}
