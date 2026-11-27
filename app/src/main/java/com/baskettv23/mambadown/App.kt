package com.baskettv23.mambadown

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.I18n
import com.baskettv23.mambadown.core.Settings
import com.baskettv23.mambadown.debrid.Debrid
import com.baskettv23.mambadown.debrid.RealDebrid
import com.baskettv23.mambadown.debrid.TorBox
import com.baskettv23.mambadown.dl.Engine
import com.baskettv23.mambadown.meta.Tmdb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        G.init(this)
    }
}

object G {
    lateinit var ctx: Context
    lateinit var settings: Settings
    lateinit var torbox: TorBox
    lateinit var rd: RealDebrid
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val pendingLink = MutableStateFlow<String?>(null)
    val accounts = MutableStateFlow<Map<String, String>>(emptyMap())

    fun init(app: Application) {
        ctx = app
        settings = Settings(app)
        settings.primeSecrets()
        I18n.lang.value = settings.cfg.value.lang
        torbox = TorBox(settings)
        rd = RealDebrid(settings)
        AppLog.i("App", "started v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Engine.init(app)
        AppLog.i("DI", "initialised (db=${Engine.jobs.value.size} records)")
        val interrupted = Engine.markInterruptedOnStart()
        val retried = Engine.rearmInterrupted()
        AppLog.i("ResumeWorker", "resume worker: retried=$retried interrupted=$interrupted")
        Engine.pump()
        app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                AppLog.i("NetworkMonitor", "network available — re-arming interrupted transfers")
                Engine.rearmInterrupted()
                Engine.pump()
            }
        })
        checkAccounts()
    }

    fun debrids(): List<Debrid> = listOf(torbox, rd)
    fun linked(): List<Debrid> = debrids().filter { it.isLinked() }
    fun tmdb(): Tmdb? = settings.secret("tmdb_key")?.takeIf { it.isNotBlank() }?.let { Tmdb(it) }

    fun checkAccounts() {
        scope.launch {
            val m = mutableMapOf<String, String>()
            for (d in debrids()) {
                if (!d.isLinked()) continue
                m[d.id] = try { d.account().ifBlank { "ok" } } catch (e: Exception) {
                    AppLog.w("AccountAuth", "${d.id} token check failed: ${e.message}"); "!"
                }
            }
            accounts.value = m
        }
    }
}
