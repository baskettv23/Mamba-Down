package com.baskettv23.mambadown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.dl.Engine
import com.baskettv23.mambadown.dl.Job
import com.baskettv23.mambadown.dl.St

private fun stateLabel(s: String) = when (s) {
    St.QUEUED -> tr("En cola", "Queued")
    St.RESOLVING -> tr("Preparando", "Preparing")
    St.DOWNLOADING -> tr("Descargando", "Downloading")
    St.PAUSED -> tr("En pausa", "Paused")
    St.INTERRUPTED -> tr("Interrumpida", "Interrupted")
    St.DONE -> tr("Completada", "Completed")
    else -> tr("Error", "Failed")
}

private fun stateColor(s: String) = when (s) {
    St.DONE -> C.Green
    St.FAILED -> C.Red
    St.DOWNLOADING, St.RESOLVING -> C.Orange
    else -> C.Muted
}

@Composable
fun DownloadsScreen() {
    val jobs by Engine.jobs.collectAsState()
    var confirm by remember { mutableStateOf<Job?>(null) }

    confirm?.let { j ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = C.Card,
            title = { Text(tr("Quitar transferencia", "Remove transfer"), color = C.Text) },
            text = { Text(j.fileName.ifBlank { j.title }, color = C.Muted) },
            confirmButton = {
                TextButton(onClick = { Engine.remove(j.id, true); confirm = null }) { Text(tr("Quitar y borrar parcial", "Remove and delete partial"), color = C.Red) }
            },
            dismissButton = {
                TextButton(onClick = { Engine.remove(j.id, false); confirm = null }) { Text(tr("Solo quitar", "Just remove"), color = C.Text) }
            },
        )
    }

    if (jobs.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(C.Card), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.CloudDownload, null, tint = C.Green, modifier = Modifier.size(42.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(tr("Aún no hay transferencias", "No transfers yet"), color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                tr("Encola un enlace directo o un magnet desde Buscar, o elige un título en Descubrir y descarga un stream con TorBox o Real-Debrid.",
                    "Queue a direct link or a magnet from Search, or pick a title in Discover and download a stream with TorBox or Real-Debrid."),
                color = C.Muted, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { Header(tr("Descargas", "Downloads"), "${jobs.count { it.active }} ${tr("activas", "active")} · ${jobs.size} total") }
                if (jobs.any { it.state == St.DONE }) Btn(tr("Limpiar", "Clear"), Icons.Outlined.DoneAll) { Engine.clearFinished() }
                Spacer(Modifier.width(12.dp))
            }
        }
        items(jobs, key = { it.id }) { j ->
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ep = if (j.season != null && j.episode != null) " · S%02dE%02d".format(j.season, j.episode) else ""
                    Text(j.title + ep, color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    MonoLabel(stateLabel(j.state).uppercase(), color = stateColor(j.state), size = 11.sp, spacing = 1.sp)
                }
                if (j.fileName.isNotBlank()) MonoLabel(j.fileName, size = 11.sp, spacing = 0.sp)
                if (j.state == St.DOWNLOADING || j.state == St.RESOLVING || j.bytes > 0) {
                    if (j.total > 0) LinearProgressIndicator(progress = { j.progress }, Modifier.fillMaxWidth(), color = stateColor(j.state), trackColor = C.Field)
                    else if (j.active) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Orange, trackColor = C.Field)
                }
                val sizes = buildString {
                    if (j.bytes > 0 || j.total > 0) append("${fmtBytes(j.bytes)} / ${if (j.total > 0) fmtBytes(j.total) else "?"}")
                    if (j.state == St.DOWNLOADING && j.speed > 0) append(" · ${fmtBytes(j.speed)}/s")
                    if (j.total > 0 && j.state != St.DONE) append(" · ${(j.progress * 100).toInt()}%")
                }
                if (sizes.isNotBlank()) MonoLabel(sizes, color = C.Text.copy(alpha = 0.7f), size = 12.sp, spacing = 0.sp)
                val info = j.status.ifBlank { j.error }
                if (info.isNotBlank()) Text(info, color = if (j.state == St.FAILED) C.Red else C.Muted, fontSize = 13.sp, maxLines = 2)
                Row {
                    MonoLabel(when (j.provider) { "torbox" -> "TorBox"; "rd" -> "Real-Debrid"; else -> tr("Directo", "Direct") }, size = 11.sp, spacing = 1.sp, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                    when (j.state) {
                        St.QUEUED, St.RESOLVING, St.DOWNLOADING ->
                            IconButton(onClick = { Engine.pause(j.id) }) { Icon(Icons.Outlined.Pause, null, tint = C.Text) }
                        St.PAUSED, St.INTERRUPTED ->
                            IconButton(onClick = { Engine.resume(j.id) }) { Icon(Icons.Outlined.PlayArrow, null, tint = C.Green) }
                        St.FAILED ->
                            IconButton(onClick = { Engine.resume(j.id) }) { Icon(Icons.Outlined.Replay, null, tint = C.Orange) }
                    }
                    IconButton(onClick = { if (j.state == St.DONE) Engine.remove(j.id, false) else confirm = j }) {
                        Icon(Icons.Outlined.Delete, null, tint = C.Muted)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
