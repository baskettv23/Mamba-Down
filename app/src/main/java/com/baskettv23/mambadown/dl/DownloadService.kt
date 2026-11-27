package com.baskettv23.mambadown.dl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.baskettv23.mambadown.R
import com.baskettv23.mambadown.core.AppLog
import com.baskettv23.mambadown.core.tr
import com.baskettv23.mambadown.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val nid = 42

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Transferencias", NotificationManager.IMPORTANCE_LOW))
        scope.launch {
            Engine.jobs.collectLatest { list ->
                if (!Engine.hasWork() && list.none { it.state == St.QUEUED || it.state == St.RESOLVING || it.state == St.DOWNLOADING }) {
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    nm.notify(nid, build(list))
                }
            }
        }
    }

    private fun build(list: List<Job>): Notification {
        val act = list.filter { it.state == St.DOWNLOADING || it.state == St.RESOLVING }
        val tot = act.sumOf { maxOf(it.total, 0) }
        val got = act.sumOf { it.bytes }
        val pct = if (tot > 0) (got * 100 / tot).toInt() else 0
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(tr("${act.size} transferencias activas", "${act.size} active transfers"))
            .setContentText(act.firstOrNull()?.let { it.fileName.ifBlank { it.title } } ?: "MambaDown")
            .setProgress(100, pct, tot <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, nid, build(Engine.jobs.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: Exception) {
            AppLog.w("Service", "foreground start failed: ${e.message}")
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CH = "transfers"
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
            } catch (e: Exception) {
                AppLog.w("Service", "cannot start now: ${e.message}")
            }
        }
    }
}
