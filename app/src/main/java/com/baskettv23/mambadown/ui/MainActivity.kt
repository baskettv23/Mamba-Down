package com.baskettv23.mambadown.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.meta.Title

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = C.Orange, background = C.Bg, surface = C.Card, onSurface = C.Text)) {
                Root()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i ?: return
        val link = when (i.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { t ->
                Regex("(magnet:\\?\\S+|https://\\S+)").find(t)?.value
            }
            else -> null
        }
        if (!link.isNullOrBlank()) G.pendingLink.value = link
    }
}

private data class Tab(val es: String, val en: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Buscar", "Search", Icons.Outlined.Search),
    Tab("Descubrir", "Discover", Icons.Outlined.Explore),
    Tab("Descargas", "Downloads", Icons.Outlined.Download),
    Tab("Ajustes", "Settings", Icons.Outlined.Settings),
    Tab("Registro", "Log", Icons.Outlined.Terminal),
)

@Composable
fun Root() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Title?>(null) }
    val pending by G.pendingLink.collectAsState()
    LaunchedEffect(pending) { if (pending != null) { tab = 0; detail = null } }
    BackHandler(enabled = detail != null) { detail = null }

    Scaffold(
        containerColor = C.Bg,
        contentWindowInsets = WindowInsets.systemBars,
        bottomBar = {
            Column {
                HorizontalDivider(color = C.Line)
                Row(Modifier.fillMaxWidth().background(C.Bg).navigationBarsPadding().padding(vertical = 10.dp)) {
                    tabs.forEachIndexed { i, t ->
                        val color = if (i == tab) C.Orange else C.Muted
                        Column(
                            Modifier.weight(1f).clickable { tab = i; detail = null },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(t.icon, null, tint = color, modifier = Modifier.size(26.dp))
                            MonoLabel(tr(t.es, t.en), color = color, size = 12.sp, spacing = 1.sp)
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = detail
            if (d != null) DetailScreen(d) { detail = null }
            else when (tab) {
                0 -> SearchScreen { detail = it }
                1 -> DiscoverScreen { detail = it }
                2 -> DownloadsScreen()
                3 -> SettingsScreen()
                else -> LogScreen()
            }
        }
    }
}
