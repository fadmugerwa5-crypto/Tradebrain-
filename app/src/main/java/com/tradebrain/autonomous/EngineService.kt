package com.tradebrain.autonomous

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Keeps the mission alive when the app is in the background. */
class EngineService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "tradebrain_engine"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(channel, "TradeBrain engine", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, channel)
            .setContentTitle("TradeBrain is running")
            .setContentText("Paper trading mission is active")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, n)
        }
        EngineHost.start(applicationContext)
        return START_STICKY
    }

    override fun onDestroy() {
        EngineHost.stop()
        super.onDestroy()
    }
}
