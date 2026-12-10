package com.example.systemmonitor

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.widget.TextView
import java.io.File
import java.util.Locale

class OverlayService : Service() {
    companion object {
        const val ACTION_START = "com.example.systemmonitor.START"
        private const val CHANNEL = "system_monitor"
        private const val NOTIFICATION_ID = 41
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private var panel: TextView? = null
    private val updater = object : Runnable {
        override fun run() {
            panel?.text = buildStats()
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("System Monitor работает")
            .setContentText("Нажмите, чтобы открыть настройки монитора")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION_ID, notification)
        showOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun showOverlay() {
        if (panel != null) return
        val view = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(14, 10, 14, 10)
            setBackgroundColor(0xDD15191F.toInt())
            text = "System Monitor"
        }
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 18; y = 140 }

        var startX = 0f; var startY = 0f; var initialX = 0; var initialY = 0
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { startX = event.rawX; startY = event.rawY; initialX = params.x; initialY = params.y; true }
                MotionEvent.ACTION_MOVE -> { params.x = initialX - (event.rawX - startX).toInt(); params.y = initialY + (event.rawY - startY).toInt(); windowManager.updateViewLayout(view, params); true }
                else -> false
            }
        }
        windowManager.addView(view, params)
        panel = view
        handler.post(updater)
    }

    private fun buildStats(): String {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val used = mi.totalMem - mi.availMem
        val ram = String.format(Locale.US, "%.1f / %.1f GB", used / 1e9, mi.totalMem / 1e9)
        val batteryTemp = try {
            val intent = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val t = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (t > 0) String.format(Locale.US, "%.1f°C", t / 10f) else "н/д"
        } catch (_: Exception) { "н/д" }
        val cpuTemp = readCpuTemperature()
        val freq = readCpuFrequency()
        return "CPU temp  $cpuTemp\nRAM  $ram\nБатарея  $batteryTemp\nCPU freq  $freq\n⋮  перетащите, чтобы переместить"
    }

    private fun readCpuTemperature(): String {
        return try {
            val zones = File("/sys/class/thermal").listFiles()
                ?.filter { it.name.startsWith("thermal_zone") } ?: return "н/д"
            val temps = zones.mapNotNull { zone ->
                val type = File(zone, "type").takeIf { it.canRead() }?.readText()?.trim()?.lowercase(Locale.ROOT) ?: return@mapNotNull null
                if (!listOf("cpu", "soc", "ap", "mtktscpu").any { type.contains(it) }) return@mapNotNull null
                val raw = File(zone, "temp").takeIf { it.canRead() }?.readText()?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
                val celsius = if (raw > 1000) raw / 1000.0 else if (raw > 100) raw / 10.0 else raw
                celsius.takeIf { it in 0.0..125.0 }
            }
            val hottest = temps.maxOrNull() ?: return "н/д"
            String.format(Locale.US, "%.1f°C", hottest)
        } catch (_: Exception) { "н/д" }
    }

    private fun readCpuFrequency(): String {
        return try {
            val f = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
            if (f.canRead()) "${f.readText().trim().toLong() / 1000} MHz" else "недоступно"
        } catch (_: Exception) { "недоступно" }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "System Monitor", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(updater)
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
