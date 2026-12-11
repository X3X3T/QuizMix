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
    private data class DiskSnapshot(val sectorsRead: Long, val sectorsWritten: Long, val ioMillis: Long)
    private var previousDisk: DiskSnapshot? = null
    private var previousDiskTime = 0L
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
        val diskStats = readDiskStats()
        val lines = mutableListOf<String>()
        if (prefs.getBoolean("show_cpu_temp", true)) lines += "CPU TEMP   $cpuTemp"
        if (prefs.getBoolean("show_ram", true)) lines += "RAM        $ram"
        if (prefs.getBoolean("show_battery", true)) lines += "BATTERY    $batteryTemp"
        if (prefs.getBoolean("show_freq", true)) lines += "CPU FREQ   $freq"
        if (prefs.getBoolean("show_disk", true)) lines += diskStats
        return if (lines.isEmpty()) "SYSTEM MONITOR\nНет показателей" else lines.joinToString("\n")
    }

    private fun readCpuTemperature(): String {
        data class Candidate(val source: String, val file: File)
        val candidates = mutableListOf<Candidate>()
        val scanErrors = mutableListOf<String>()
        fun addThermal(root: File) {
            val entries = root.listFiles()
            if (entries == null) { scanErrors += root.path + ": list inaccessible"; return }
            entries.filter { it.name.startsWith("thermal_zone") }.forEach { zone ->
                val typeFile = File(zone, "type")
                val tempFile = File(zone, "temp")
                try {
                    if (typeFile.canRead() && tempFile.canRead()) {
                        val type = typeFile.readText().trim().lowercase(Locale.ROOT)
                        if (listOf("cpu", "soc", "ap", "mtk", "little", "big", "cluster").any { type.contains(it) }) candidates += Candidate("thermal:" + zone.path + " type=" + type, tempFile)
                    }
                } catch (e: Exception) { scanErrors += zone.path + ": " + e.javaClass.simpleName }
            }
        }
        try {
            addThermal(File("/sys/class/thermal"))
            addThermal(File("/sys/devices/virtual/thermal"))
            val hwRoot = File("/sys/class/hwmon")
            val hwmons = hwRoot.listFiles()
            if (hwmons == null) scanErrors += hwRoot.path + ": list inaccessible"
            hwmons?.forEach { hw ->
                try {
                    val chip = File(hw, "name").takeIf { it.canRead() }?.readText()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    hw.listFiles()?.filter { it.name.matches(Regex("temp[0-9]+_input")) }?.forEach { temp ->
                        val label = File(hw, temp.name.removeSuffix("_input") + "_label").takeIf { it.canRead() }?.readText()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                        val identity = chip + " " + label
                        if (listOf("cpu", "soc", "ap", "mtk", "cluster").any { identity.contains(it) }) candidates += Candidate("hwmon:" + temp.path + " chip=" + chip + " label=" + label, temp)
                    }
                } catch (e: Exception) { scanErrors += hw.path + ": " + e.javaClass.simpleName }
            }
            val readings = candidates.mapNotNull { candidate ->
                try {
                    val rawText = candidate.file.readText().trim()
                    val raw = rawText.toDoubleOrNull() ?: return@mapNotNull null
                    val celsius = if (raw > 1000) raw / 1000.0 else if (raw > 100) raw / 10.0 else raw
                    if (celsius in 0.0..125.0) Triple(candidate, rawText, celsius) else null
                } catch (e: Exception) { scanErrors += candidate.file.path + ": " + e.javaClass.simpleName; null }
            }
            val selected = readings.maxByOrNull { it.third }
            val now = System.currentTimeMillis()
            val logFile = File(filesDir, "temperature_trace.txt")
            val lines = readings.map { item -> now.toString() + " | " + item.first.source + " | raw=" + item.second + " | celsius=" + String.format(Locale.US, "%.1f", item.third) }.ifEmpty { listOf(now.toString() + " | NO_MATCH | candidates=" + candidates.size + " | errors=" + scanErrors.joinToString(";")) }
            try {
                val previous = if (logFile.exists()) logFile.readLines().takeLast(119) else emptyList()
                logFile.writeText((previous + lines).joinToString("\n", postfix = "\n"))
            } catch (_: Exception) { }
            return selected?.let { String.format(Locale.US, "%.1f°C", it.third) } ?: "н/д"
        } catch (_: Exception) { return "н/д" }
    }

    private fun readDiskStats(): List<String> {
        val excluded = listOf("dm-", "loop", "ram", "zram", "md", "fd", "sr")
        fun isVirtual(name: String) = excluded.any { name.startsWith(it) }
        val diskstats = File("/proc/diskstats")
        val rows = try {
            if (!diskstats.canRead()) return listOf("DISK       /proc недоступен")
            diskstats.readLines()
        } catch (e: Exception) {
            return listOf("DISK       ошибка /proc: ${e.javaClass.simpleName}")
        }
        val sysBlock = File("/sys/block")
        val listedNames = try { sysBlock.listFiles()?.map { it.name }?.toSet().orEmpty() } catch (_: Exception) { emptySet() }
        val parsed = rows.mapNotNull { line ->
            val p = line.trim().split(Regex("\\s+"))
            if (p.size < 14) return@mapNotNull null
            val name = p[2]
            if (isVirtual(name) || File("/sys/class/block/$name/partition").exists()) return@mapNotNull null
            if (listedNames.isNotEmpty() && name !in listedNames) return@mapNotNull null
            val read = p[5].toLongOrNull() ?: return@mapNotNull null
            val written = p[9].toLongOrNull() ?: return@mapNotNull null
            val busy = p[12].toLongOrNull() ?: return@mapNotNull null
            Triple(name, read, written) to busy
        }
        if (parsed.isEmpty()) {
            val sysInfo = if (listedNames.isEmpty()) "sys/block пуст или закрыт" else "устройства: ${listedNames.joinToString(",")}"
            return listOf("DISK       нет счётчиков", "DISK INFO  $sysInfo", "DISK INFO  diskstats строк: ${rows.size}")
        }
        val readSectors = parsed.sumOf { it.first.second }
        val writtenSectors = parsed.sumOf { it.first.third }
        val ioMillis = parsed.sumOf { it.second }
        val now = SystemClock.elapsedRealtime()
        val current = DiskSnapshot(readSectors, writtenSectors, ioMillis)
        val old = previousDisk
        val elapsed = (now - previousDiskTime).coerceAtLeast(1L)
        previousDisk = current
        previousDiskTime = now
        if (old == null) return listOf("DISK R/W   измерение…", "DISK BUSY  —", "DISK DEV   ${parsed.joinToString(",") { it.first.first }}")
        val readDelta = (current.sectorsRead - old.sectorsRead).coerceAtLeast(0L)
        val writeDelta = (current.sectorsWritten - old.sectorsWritten).coerceAtLeast(0L)
        val ioDelta = (current.ioMillis - old.ioMillis).coerceAtLeast(0L)
        val readRate = readDelta * 512.0 / elapsed * 1000.0 / (1024.0 * 1024.0)
        val writeRate = writeDelta * 512.0 / elapsed * 1000.0 / (1024.0 * 1024.0)
        val busy = (ioDelta.toDouble() / elapsed * 100.0).coerceIn(0.0, 100.0)
        val totalRead = readSectors * 512.0 / (1024.0 * 1024.0 * 1024.0)
        val totalWritten = writtenSectors * 512.0 / (1024.0 * 1024.0 * 1024.0)
        return listOf(
            String.format(Locale.US, "DISK R/W   R %.1f / W %.1f MB/s", readRate, writeRate),
            String.format(Locale.US, "DISK BUSY  %.0f%%", busy),
            String.format(Locale.US, "DISK TOTAL R %.1f / W %.1f GB", totalRead, totalWritten)
        )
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
