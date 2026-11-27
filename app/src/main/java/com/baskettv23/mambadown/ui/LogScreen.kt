package com.baskettv23.mambadown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen() {
    val entries by AppLog.entries.collectAsState()
    var filter by remember { mutableStateOf<AppLog.Level?>(null) }
    val clip = LocalClipboardManager.current
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val shown = entries.filter { filter == null || it.level == filter }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Registro", "Log"), color = C.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    MonoLabel("${entries.size} ${tr("eventos", "events")} · ${entries.count { it.level == AppLog.Level.ERROR }} ${tr("errores", "errors")} · ${tr("secretos ocultos", "secrets hidden")}", size = 13.sp)
                }
                Btn(tr("Copiar", "Copy"), Icons.Outlined.Link) {
                    clip.setText(AnnotatedString(entries.reversed().joinToString("\n") { "${fmt.format(Date(it.time))} ${it.level} ${it.tag} ${it.msg}" }))
                    toast(tr("Copiado", "Copied"))
                }
                Btn(tr("Borrar", "Clear"), Icons.Outlined.Delete) { AppLog.clear() }
            }
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChipMono("ALL", filter == null) { filter = null }
                AppLog.Level.values().forEach { l -> FilterChipMono(l.name, filter == l) { filter = l } }
            }
        }
        items(shown) { e ->
            val color = when (e.level) { AppLog.Level.ERROR -> C.Red; AppLog.Level.WARN -> C.Orange; else -> C.Muted }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card).padding(14.dp)) {
                Box(Modifier.width(3.dp).height(40.dp).background(color))
                Spacer(Modifier.width(12.dp))
                Column {
                    Row {
                        MonoLabel(fmt.format(Date(e.time)), size = 14.sp, spacing = 1.sp)
                        Spacer(Modifier.width(10.dp))
                        MonoLabel(e.tag, color = C.Text, size = 14.sp, spacing = 1.sp)
                    }
                    MonoLabel(e.msg, color = C.Text, size = 15.sp, spacing = 0.sp)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
