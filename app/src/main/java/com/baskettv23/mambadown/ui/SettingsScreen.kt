package com.baskettv23.mambadown.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baskettv23.mambadown.BuildConfig
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.Cfg
import com.baskettv23.mambadown.core.I18n
import com.baskettv23.mambadown.core.Updater
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.debrid.Debrid
import com.baskettv23.mambadown.debrid.DeviceCode
import com.baskettv23.mambadown.debrid.TorBox
import com.baskettv23.mambadown.dl.Engine
import com.baskettv23.mambadown.meta.Stremio
import com.baskettv23.mambadown.meta.Tmdb
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val cfg by G.settings.cfg.collectAsState()
    val secV by G.settings.secretsVersion.collectAsState()
    val accounts by G.accounts.collectAsState()
    val scope = rememberCoroutineScope()
    var linking by remember { mutableStateOf<Debrid?>(null) }

    linking?.let { d -> LinkDialog(d) { linking = null; G.checkAccounts() } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(tr("Ajustes", "Settings"))

        // IDIOMA
        Section(tr("Idioma", "Language"), Icons.Outlined.Bolt, C.Orange, trailing = { Badge(cfg.lang.uppercase(), C.Orange, Icons.Outlined.History) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill("English", cfg.lang == "en") { G.settings.update { it.copy(lang = "en") }; I18n.lang.value = "en" }
                Pill("Español", cfg.lang == "es") { G.settings.update { it.copy(lang = "es") }; I18n.lang.value = "es" }
            }
        }

        // CUENTAS DEBRID
        Section(tr("Cuentas debrid", "Debrid accounts"), Icons.Outlined.Shield, C.Green, trailing = {
            TextButton(onClick = { G.checkAccounts(); toast(tr("Comprobando…", "Checking…")) }) {
                Icon(Icons.Outlined.Refresh, null, tint = C.Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                MonoLabel(tr("Comprobar", "Check"), size = 13.sp)
            }
        }) {
            Text(
                tr("Vincula una cuenta con un código: abre la página del proveedor, escribe el código y listo. No hay ningún token de API que copiar y la credencial nunca sale del dispositivo.",
                    "Link an account with a code: open the provider page, enter the code and you're done. No API token to copy, and the credential never leaves the device."),
                color = C.Muted, fontSize = 16.sp,
            )
            key(secV) {
                G.debrids().forEach { d ->
                    HorizontalDivider(color = C.Line)
                    Text(d.name, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val acc = accounts[d.id]
                        if (d.isLinked()) Badge(tr("VINCULADA", "LINKED"), if (acc == "!") C.Red else C.Green, Icons.Outlined.Key)
                        else Badge(tr("SIN VINCULAR", "NOT LINKED"), C.Muted, Icons.Outlined.Key)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (d.isLinked()) (acc?.takeIf { it != "!" && it != "ok" } ?: "") else d.linkUrl,
                            color = C.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f),
                        )
                        if (d.isLinked()) Btn(tr("Desvincular", "Unlink"), Icons.Outlined.LinkOff) { d.unlink(); G.checkAccounts(); AppLog.i("AccountAuth", "${d.id} unlinked") }
                        else Btn(tr("Vincular", "Link"), Icons.Outlined.Link) { linking = d }
                    }
                }
            }
            Text(tr("Las credenciales vinculadas se cifran con una clave del Android Keystore y se excluyen de las copias.",
                "Linked credentials are encrypted with an Android Keystore key and excluded from backups."), color = C.Muted, fontSize = 15.sp)
        }

        // PRIVACIDAD
        Section(tr("Privacidad y seguridad", "Privacy & security"), Icons.Outlined.Key, C.Green) {
            InfoRow(tr("Destino", "Network"), tr("Solo HTTPS · texto claro bloqueado", "HTTPS only · cleartext blocked"))
            InfoRow(tr("Cuentas debrid", "Debrid accounts"), "AES-256-GCM · Android Keystore")
            InfoRow(tr("Copia y restauración", "Backup & restore"), tr("Excluidos (nube + transferencia)", "Excluded (cloud + transfer)"))
            InfoRow(tr("Registro", "Log"), tr("Credenciales ocultadas automáticamente", "Credentials redacted automatically"))
        }

        // METADATOS
        MetadataSection(cfg, secV)

        // ALMACENAMIENTO
        StorageSection(cfg)

        // COPIA
        BackupSection(cfg)

        // ACTUALIZACIONES
        UpdateSection()

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MetadataSection(cfg: Cfg, secV: Int) {
    val scope = rememberCoroutineScope()
    var tmdb by remember { mutableStateOf("") }
    var tmdbMsg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var catalog by remember(cfg.catalogUrl) { mutableStateOf(cfg.catalogUrl) }
    var catMsg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var stream by remember(cfg.streamUrl) { mutableStateOf(cfg.streamUrl) }
    var streamMsg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val hasKey = remember(secV) { G.tmdb() != null }

    Section(tr("Metadatos", "Metadata"), Icons.Outlined.Search, C.Orange) {
        Text(tr("Opcional: una clave gratuita de TMDB activa Descubrir y la búsqueda. Los enlaces directos funcionan sin ella.",
            "Optional: a free TMDB key enables Discover and search. Direct links work without it."), color = C.Muted, fontSize = 16.sp)
        Input(tmdb, { tmdb = it }, if (hasKey) tr("Clave guardada (••••)", "Key saved (••••)") else tr("Clave de API de TMDB", "TMDB API key"), password = true)
        Row {
            Btn(tr("Guardar", "Save"), Icons.Outlined.CheckCircle) {
                val k = tmdb.trim()
                if (k.isBlank()) return@Btn
                scope.launch {
                    if (Tmdb(k).validate()) {
                        G.settings.setSecret("tmdb_key", k); tmdb = ""
                        tmdbMsg = tr("Clave validada — guardada", "Key validated — saved") to true
                        AppLog.i("Metadata", "tmdb key validated")
                    } else tmdbMsg = tr("Clave no válida", "Invalid key") to false
                }
            }
            Btn(tr("Borrar", "Delete"), Icons.Outlined.Delete) { G.settings.setSecret("tmdb_key", null); tmdbMsg = null }
        }
        tmdbMsg?.let { StatusLine(it) }

        Input(catalog, { catalog = it }, tr("URL del add-on de catálogos", "Catalog add-on URL"))
        MonoLabel(tr("Base del manifest de un add-on de catálogos Stremio, p. ej. https://v3-cinemeta.strem.io",
            "Base of a Stremio catalog add-on manifest, e.g. https://v3-cinemeta.strem.io"), size = 13.sp, spacing = 1.sp)
        Btn(tr("Guardar", "Save"), Icons.Outlined.CheckCircle) {
            scope.launch { catMsg = saveAddon(catalog) { u -> G.settings.update { it.copy(catalogUrl = u) } } }
        }
        catMsg?.let { StatusLine(it) }

        Input(stream, { stream = it }, tr("URL del add-on de streams", "Stream add-on URL"))
        MonoLabel(tr("Add-on Stremio que devuelve streams (magnets o enlaces) para un título. Lo eliges tú.",
            "Stremio add-on that returns streams (magnets or links) for a title. Your choice."), size = 13.sp, spacing = 1.sp)
        Btn(tr("Guardar", "Save"), Icons.Outlined.CheckCircle) {
            scope.launch { streamMsg = saveAddon(stream) { u -> G.settings.update { it.copy(streamUrl = u) } } }
        }
        streamMsg?.let { StatusLine(it) }
    }
}

private suspend fun saveAddon(raw: String, save: (String) -> Unit): Pair<String, Boolean> {
    val u = raw.trim()
    if (u.isBlank()) { save(""); return tr("Quitado", "Removed") to true }
    if (!u.startsWith("https://")) return tr("Solo HTTPS", "HTTPS only") to false
    return try {
        Stremio.catalogs(u) // valida que el manifest responde
        save(Stremio.norm(u))
        AppLog.i("Metadata", "add-on saved")
        tr("Add-on validado — guardado", "Add-on validated — saved") to true
    } catch (e: Exception) {
        tr("No se pudo leer el manifest", "Could not read manifest") to false
    }
}

@Composable
private fun StatusLine(p: Pair<String, Boolean>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("●", color = if (p.second) C.Green else C.Red)
        Spacer(Modifier.width(10.dp))
        Text(p.first, color = if (p.second) C.Green else C.Red, fontSize = 17.sp)
    }
}

@Composable
private fun StorageSection(cfg: Cfg) {
    val ctx = LocalContext.current
    var movies by remember(cfg.moviesDir) { mutableStateOf(cfg.moviesDir) }
    var series by remember(cfg.seriesDir) { mutableStateOf(cfg.seriesDir) }
    var parallel by remember(cfg.parallel) { mutableFloatStateOf(cfg.parallel.toFloat()) }
    var conns by remember(cfg.connections) { mutableFloatStateOf(cfg.connections.toFloat()) }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            G.settings.update { it.copy(treeUri = uri.toString()) }
            AppLog.i("Storage", "custom folder selected")
        }
    }

    Section(tr("Almacenamiento", "Storage"), Icons.Outlined.Download, C.Green) {
        InfoRow(tr("Destino", "Destination"), if (cfg.treeUri.isBlank()) "Download/MambaDown" else tr("Carpeta personalizada (SAF)", "Custom folder (SAF)"))
        Row {
            Btn(tr("Elegir carpeta", "Choose folder"), Icons.Outlined.Folder) { pickTree.launch(null) }
            if (cfg.treeUri.isNotBlank()) Btn(tr("Usar Descargas", "Use Downloads"), Icons.Outlined.Delete) { G.settings.update { it.copy(treeUri = "") } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) { MonoLabel(tr("Películas", "Movies"), size = 12.sp); Input(movies, { movies = it }, "Movies") }
            Column(Modifier.weight(1f)) { MonoLabel(tr("Series", "Series"), size = 12.sp); Input(series, { series = it }, "Series") }
        }
        Btn(tr("Guardar carpetas", "Save folders"), Icons.Outlined.Folder) {
            G.settings.update { it.copy(moviesDir = movies.trim().ifBlank { "Movies" }, seriesDir = series.trim().ifBlank { "Series" }) }
            toast(tr("Guardado", "Saved"))
        }
        Text(tr("Las series van a <serie> (año)/Season NN y las películas a <título> (año).",
            "Series go to <series> (year)/Season NN and movies to <title> (year)."), color = C.Muted, fontSize = 16.sp)
        Row {
            Text(tr("Descargas en paralelo", "Parallel downloads"), color = C.Muted, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(parallel.toInt().toString(), color = C.Text, fontSize = 18.sp)
        }
        Slider(
            value = parallel, onValueChange = { parallel = it }, valueRange = 1f..4f, steps = 2,
            onValueChangeFinished = { G.settings.update { it.copy(parallel = parallel.toInt()) }; Engine.pump() },
            colors = SliderDefaults.colors(thumbColor = C.Orange, activeTrackColor = C.Orange, inactiveTrackColor = C.Field),
        )
        Row {
            Text(tr("Conexiones por descarga", "Connections per download"), color = C.Muted, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(conns.toInt().toString(), color = C.Text, fontSize = 18.sp)
        }
        Slider(
            value = conns, onValueChange = { conns = it }, valueRange = 1f..16f, steps = 14,
            onValueChangeFinished = { G.settings.update { it.copy(connections = conns.toInt()) } },
            colors = SliderDefaults.colors(thumbColor = C.Orange, activeTrackColor = C.Orange, inactiveTrackColor = C.Field),
        )
        Text(tr("Parte cada archivo en trozos y los baja a la vez. Más conexiones = más velocidad (8 va bien; si el servidor se queja, baja el número).",
            "Splits each file into chunks downloaded at once. More connections = more speed (8 works well; lower it if the server complains)."), color = C.Muted, fontSize = 15.sp)
        Toggle(tr("Quitar completadas", "Remove completed"), tr("Eliminar la entrada cuando el archivo se publica", "Remove the entry once the file is published"), cfg.removeCompleted) { v ->
            G.settings.update { it.copy(removeCompleted = v) }
        }
        Toggle(tr("Solo Wi-Fi", "Wi-Fi only"), tr("No iniciar descargas en conexiones medidas", "Don't start downloads on metered connections"), cfg.wifiOnly) { v ->
            G.settings.update { it.copy(wifiOnly = v) }; Engine.pump()
        }
    }
}

@Composable
private fun BackupSection(cfg: Cfg) {
    val ctx = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(cfg.toJson(includeDevice = false).put("app", "MambaDown").put("version", BuildConfig.VERSION_NAME).toString(2).toByteArray())
            }
            AppLog.i("Backup", "settings exported"); toast(tr("Exportado", "Exported"))
        } catch (e: Exception) { AppLog.e("Backup", "export failed: ${e.message}") }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val txt = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
            val o = JSONObject(txt)
            G.settings.update { cur -> Cfg.fromJson(o, cur).copy(treeUri = cur.treeUri) }
            I18n.lang.value = G.settings.cfg.value.lang
            AppLog.i("Backup", "settings imported"); toast(tr("Importado", "Imported"))
        } catch (e: Exception) { AppLog.e("Backup", "import failed: ${e.message}"); toast(tr("Archivo no válido", "Invalid file")) }
    }
    Section(tr("Copia y restauración", "Backup & restore"), Icons.Outlined.CloudDownload, C.Green) {
        Text(tr("Las actualizaciones conservan tus datos. Para reinstalar o cambiar de dispositivo, exporta la configuración (las credenciales nunca se incluyen) e impórtala después.",
            "Updates keep your data. To reinstall or switch devices, export the settings (credentials are never included) and import them later."), color = C.Muted, fontSize = 16.sp)
        Row {
            Btn(tr("Exportar", "Export"), Icons.Outlined.Link) { export.launch("mambadown-ajustes.json") }
            Btn(tr("Importar", "Import"), Icons.Outlined.Folder) { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }
        }
    }
}

@Composable
private fun UpdateSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf("—") }
    var rel by remember { mutableStateOf<Updater.Release?>(null) }
    var busy by remember { mutableStateOf(false) }

    Section(tr("Actualizaciones", "Updates"), Icons.Outlined.Refresh, C.Orange, trailing = { Badge("v${BuildConfig.VERSION_NAME}", C.Text, Icons.Outlined.History) }) {
        Text(tr("Se comprueba en las versiones de GitHub del proyecto. El APK se verifica por checksum y firma antes de instalar; los ajustes y las cuentas se conservan.",
            "Checked against the project's GitHub releases. The APK is verified by checksum and signature before installing; settings and accounts are kept."), color = C.Muted, fontSize = 16.sp)
        Row {
            Text(tr("Estado", "Status"), color = C.Muted, fontSize = 17.sp, modifier = Modifier.weight(1f))
            MonoLabel(state, color = C.Text, size = 15.sp, spacing = 1.sp)
        }
        val r = rel
        if (r == null) {
            Btn(tr("Buscar ahora", "Check now"), Icons.Outlined.Refresh, enabled = !busy) {
                scope.launch {
                    busy = true; state = tr("buscando…", "checking…")
                    try {
                        rel = Updater.check()
                        state = rel?.let { "v${it.version} " + tr("disponible", "available") } ?: tr("al día", "up to date")
                    } catch (e: Exception) { state = tr("error", "error"); AppLog.w("Updater", "check failed: ${e.message}") }
                    busy = false
                }
            }
        } else {
            Btn(tr("Instalar v${r.version}", "Install v${r.version}"), Icons.Outlined.Download, enabled = !busy) {
                scope.launch {
                    busy = true
                    try { Updater.install(ctx, r) { p -> state = "$p%" }; state = tr("instalando…", "installing…") }
                    catch (e: Exception) { state = tr("error", "error"); toast(e.message ?: "error"); AppLog.e("Updater", "${e.message}") }
                    busy = false
                }
            }
        }
    }
}

@Composable
private fun LinkDialog(d: Debrid, close: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var dc by remember { mutableStateOf<DeviceCode?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(d) {
        try {
            val c = d.startLink()
            dc = c
            AppLog.i("AccountAuth", "${d.id} device code issued")
            val end = System.currentTimeMillis() + c.expiresIn * 1000L
            while (System.currentTimeMillis() < end) {
                delay(c.interval * 1000L)
                val ok = try { d.pollLink(c) } catch (e: Exception) { AppLog.w("AccountAuth", "${d.id} poll: ${e.message}"); false }
                if (ok) { toast(tr("${d.name} vinculada", "${d.name} linked")); close(); return@LaunchedEffect }
            }
            err = tr("El código caducó. Vuelve a intentarlo.", "The code expired. Try again.")
        } catch (e: Exception) {
            err = e.message
            AppLog.e("AccountAuth", "${d.id} link failed: ${e.message}")
        }
    }

    AlertDialog(
        onDismissRequest = close, containerColor = C.Card,
        title = { Text(tr("Vincular ${d.name}", "Link ${d.name}"), color = C.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val c = dc
                if (c == null && err == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Orange, trackColor = C.Field)
                if (c != null) {
                    Text(tr("1. Abre esta página:", "1. Open this page:"), color = C.Muted)
                    MonoLabel(c.url.removePrefix("https://"), color = C.Orange, size = 15.sp, spacing = 0.sp)
                    Text(tr("2. Escribe el código:", "2. Enter the code:"), color = C.Muted)
                    Text(c.userCode, color = C.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, letterSpacing = 4.sp)
                    Row {
                        Btn(tr("Abrir", "Open"), Icons.Outlined.OpenInBrowser) {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        Btn(tr("Copiar", "Copy"), Icons.Outlined.ContentCopy) { clip.setText(AnnotatedString(c.userCode)); toast(tr("Código copiado", "Code copied")) }
                    }
                    Text(tr("Esperando confirmación…", "Waiting for confirmation…"), color = C.Muted, fontSize = 14.sp)
                }
                err?.let { Text(it, color = C.Red) }
                if (d is TorBox) {
                    HorizontalDivider(color = C.Line)
                    Text(tr("O pega tu clave API de TorBox:", "Or paste your TorBox API key:"), color = C.Muted, fontSize = 14.sp)
                    Input(manual, { manual = it }, "API key", password = true)
                    Btn(tr("Usar clave", "Use key"), Icons.Outlined.Key) {
                        val k = manual.trim()
                        if (k.isBlank()) return@Btn
                        scope.launch {
                            d.setKey(k)
                            try { d.account(); toast(tr("TorBox vinculada", "TorBox linked")); close() }
                            catch (e: Exception) { d.unlink(); err = tr("Clave no válida", "Invalid key") }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = close) { Text(tr("Cerrar", "Close"), color = C.Muted) } },
    )
}
