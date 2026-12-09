package com.wifishare.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

class ShareService : Service() {
    private var wifi: WifiManager.WifiLock? = null
    private var wake: PowerManager.WakeLock? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("ws", "WiFiShare", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "ws").setContentTitle("WiFiShare is running")
            .setContentText(Web.urls().firstOrNull() ?: "Connect to WiFi or a hotspot")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, n)
        @Suppress("DEPRECATION")
        wifi = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ws").apply { acquire() }
        wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ws:cpu").apply { acquire() }
        try { Web.start(Web.dir(this), assets.open("index.html").bufferedReader().readText()) } catch (e: Exception) { stopSelf() }
        return START_STICKY
    }

    override fun onDestroy() { Web.stop(); wifi?.release(); wake?.release(); super.onDestroy() }
}
