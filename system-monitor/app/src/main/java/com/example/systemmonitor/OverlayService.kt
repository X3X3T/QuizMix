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
            val prefs = getSharedPreferences("monitor_settings", MODE_PRIVATE)
            panel?.text = buildStats()
            panel?.alpha = prefs.getInt("opacity", 94).coerceIn(50, 100) / 100f
            handler.postDelayed(this, prefs.getInt("refresh_ms", 1500).coerceIn(500, 10000).toLong())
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
            setPadding(16, 13, 16, 13)
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            setBackgroundColor(0xF018202D.toInt())
            elevation = 8f
            text = "SYSTEM MONITOR"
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
        val ram = String.format(Locale.US, "%.1f GB", used / 1e9)
        val batteryTemp = try {
            val intent = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val t = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (t > 0) String.format(Locale.US, "%.1f°C", t / 10f) else "н/д"
        } catch (_: Exception) { "н/д" }
        val cpuTemp = readCpuTemperature()
        val freq = readCpuFrequency()
        val prefs = getSharedPreferences("monitor_settings", MODE_PRIVATE)
        val lines = mutableListOf<String>()
        if (prefs.getBoolean("show_cpu_temp", true)) lines += "CPU TEMP   $cpuTemp"
        if (prefs.getBoolean("show_ram", true)) lines += "RAM        $ram"
        if (prefs.getBoolean("show_battery", true)) lines += "BATTERY    $batteryTemp"
        if (prefs.getBoolean("show_freq", true)) lines += "CPU FREQ   $freq"
        return if (lines.isEmpty()) "SYSTEM MONITOR\nНет показателей" else lines.joinToString("\n")
    }

    private fun readCpuTemperature(): String {
        return try {
            val candidates = mutableListOf<Pair<String, File>>()
            listOf(
                File("/sys/class/thermal"),
                File("/sys/devices/virtual/thermal")
            ).forEach { root ->
                root.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.forEach { zone ->
                    val typeFile = File(zone, "type")
                    val tempFile = File(zone, "temp")
                    if (typeFile.canRead() && tempFile.canRead()) {
                        val type = typeFile.readText().trim().lowercase(Locale.ROOT)
                        if (listOf("cpu", "soc", "ap", "mtk", "little", "big", "cluster").any { type.contains(it) }) {
                            candidates += type to tempFile
                        }
                    }
                }
            }
            File("/sys/class/hwmon").listFiles()?.forEach { hw ->
                val chip = File(hw, "name").takeIf { it.canRead() }?.readText()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                hw.listFiles()?.filter { it.name.matches(Regex("temp[0-9]+_input")) }?.forEach { temp ->
                    val label = File(hw, temp.name.removeSuffix("_input") + "_label")
                        .takeIf { it.canRead() }?.readText()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val identity = "$chip $label"
                    if (listOf("cpu", "soc", "ap", "mtk", "cluster").any { identity.contains(it) }) {
                        candidates += identity to temp
                    }
                }
            }
            val temps = candidates.mapNotNull { (_, file) ->
                val raw = file.readText().trim().toDoubleOrNull() ?: return@mapNotNull null
                val celsius = if (raw > 1000) raw / 1000.0 else if (raw > 100) raw / 10.0 else raw
                celsius.takeIf { it in 0.0..125.0 }
            }
            val hottest = temps.maxOrNull() ?: return "н/д"
            String.format(Locale.US, "%.1f°C", hottest)
        } catch (_: Exception) { "н/д" }
    }

    private fun readCpuFrequency(): String {
        return try {
            val frequencies = mutableSetOf<Long>()
            val cpuRoot = File("/sys/devices/system/cpu")
            cpuRoot.listFiles()?.filter { it.name.matches(Regex("cpu[0-9]+")) }?.forEach { cpu ->
                val file = File(cpu, "cpufreq/scaling_cur_freq")
                if (file.canRead()) file.readText().trim().toLongOrNull()?.let { if (it > 0) frequencies += it }
            }
            File(cpuRoot, "cpufreq").listFiles()?.filter { it.name.startsWith("policy") }?.forEach { policy ->
                val file = File(policy, "scaling_cur_freq")
                if (file.canRead()) file.readText().trim().toLongOrNull()?.let { if (it > 0) frequencies += it }
            }
            val maxMhz = frequencies.maxOrNull()?.div(1000) ?: return "недоступно"
            "$maxMhz MHz"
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
