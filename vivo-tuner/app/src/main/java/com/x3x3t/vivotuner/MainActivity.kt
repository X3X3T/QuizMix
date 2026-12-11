package com.x3x3t.vivotuner

import android.app.Activity
import android.app.ActivityManager
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var cpuText: TextView
    private lateinit var ramText: TextView
    private lateinit var batteryText: TextView
    private lateinit var storageText: TextView
    private lateinit var cpuFreqText: TextView
    private lateinit var gpuFreqText: TextView
    private lateinit var thermalText: TextView
    private lateinit var adviceText: TextView
    private var previousCpu = readCpuTimes()
    private var intervalMs = 2000L
    private val bg = Color.rgb(12, 16, 24)
    private val panel = Color.rgb(25, 32, 45)
    private val accent = Color.rgb(116, 159, 255)
    private val secondary = Color.rgb(160, 174, 196)
    private val white = Color.rgb(240, 244, 250)
    private val refresh = object : Runnable {
        override fun run() { updateStats(); handler.postDelayed(this, intervalMs) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(22))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(text("VIVO TUNER  •  0.3", 13, accent, true))
        content.addView(text("Мониторинг и настройка", 25, white, true).apply { setPadding(0, dp(4), 0, dp(5)) })
        content.addView(text("Датчики Dimensity • доступные настройки OriginOS", 13, secondary, false))
        content.addView(space(16))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cpuText = metricCard(); ramText = metricCard()
        row1.addView(wrapCard("ЗАГРУЗКА CPU", cpuText), LinearLayout.LayoutParams(0, dp(100), 1f))
        row1.addView(wrapCard("ИСПОЛЬЗОВАНО ОЗУ", ramText), LinearLayout.LayoutParams(0, dp(100), 1f))
        content.addView(row1)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        batteryText = metricCard(); cpuFreqText = metricCard()
        row2.addView(wrapCard("БАТАРЕЯ", batteryText), LinearLayout.LayoutParams(0, dp(100), 1f))
        row2.addView(wrapCard("ЧАСТОТА CPU", cpuFreqText), LinearLayout.LayoutParams(0, dp(100), 1f))
        content.addView(row2)
        gpuFreqText = metricCard()
        content.addView(wrapCard("ЧАСТОТА GPU", gpuFreqText))
        thermalText = metricCard()
        content.addView(wrapCard("ТЕМПЕРАТУРНЫЕ ДАТЧИКИ", thermalText))
        storageText = metricCard()
        content.addView(wrapCard("ХРАНИЛИЩЕ", storageText))
        content.addView(space(16))

        content.addView(text("РЕЖИМ МОНИТОРИНГА", 13, accent, true))
        content.addView(text("Меняет только частоту обновления показаний приложения, не частоты чипа.", 12, secondary, false).apply { setPadding(0, dp(6), 0, dp(8)) })
        val intervalGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val options = listOf("1 сек" to 1000L, "2 сек" to 2000L, "5 сек" to 5000L)
        options.forEachIndexed { index, pair ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = pair.first
                setTextColor(white)
                buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                isChecked = pair.second == intervalMs
                setOnClickListener { intervalMs = pair.second; handler.removeCallbacks(refresh); handler.post(refresh) }
            }
            intervalGroup.addView(rb, RadioGroup.LayoutParams(0, dp(48), 1f))
        }
        content.addView(intervalGroup)
        content.addView(space(14))

        content.addView(text("ШТАТНЫЕ НАСТРОЙКИ ORIGINOS", 13, accent, true))
        content.addView(text("Эти разделы открывают настройки Android. Изменения CPU/GPU напрямую без root система не разрешает.", 12, secondary, false).apply { setPadding(0, dp(6), 0, dp(10)) })
        content.addView(actionButton("Частота обновления экрана") { openSetting(Intent(Settings.ACTION_DISPLAY_SETTINGS)) })
        content.addView(actionButton("Энергосбережение") { openSetting(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) })
        content.addView(actionButton("Расход батареи и фоновые приложения") { openSetting(Intent(Settings.ACTION_APPLICATION_SETTINGS)) })
        content.addView(actionButton("Список установленных приложений") { openSetting(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) })
        content.addView(space(14))

        content.addView(text("АНАЛИЗ СОСТОЯНИЯ", 13, accent, true))
        adviceText = text("Анализируем…", 14, white, false)
        val adviceBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 16)
            addView(adviceText)
        }
        content.addView(space(8)); content.addView(adviceBox); content.addView(space(12))
        content.addView(text("Доступность датчиков зависит от OriginOS. Если интерфейс ядра закрыт, приложение честно покажет «Недоступно». Никаких фиктивных очисток ОЗУ, убийства процессов или разгона.", 11, secondary, false))
        setContentView(root)
        updateStats()
    }

    override fun onResume() { super.onResume(); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(refresh) }

    private fun updateStats() {
        val now = readCpuTimes()
        val old = previousCpu
        previousCpu = now
        val cpu = if (old != null && now != null) {
            val total = now.first - old.first
            val idle = now.second - old.second
            if (total > 0) ((total - idle).toDouble() / total * 100.0).toInt().coerceIn(0, 100) else -1
        } else -1
        cpuText.text = if (cpu >= 0) "$cpu%" else "Недоступно"
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedGb = (mi.totalMem - mi.availMem).coerceAtLeast(0) / 1024.0 / 1024 / 1024
        val totalGb = mi.totalMem / 1024.0 / 1024 / 1024
        ramText.text = String.format(Locale.US, "%.1f / %.1f ГБ", usedGb, totalGb)
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (battery?.getIntExtra("temperature", -1) ?: -1) / 10.0
        val level = battery?.getIntExtra("level", -1) ?: -1
        val scale = battery?.getIntExtra("scale", 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        batteryText.text = (if (pct >= 0) "$pct%" else "—") + if (temp > 0) " • " + String.format(Locale.US, "%.1f°C", temp) else ""
        cpuFreqText.text = readCpuFrequencies()
        gpuFreqText.text = readGpuFrequency()
        val thermal = readThermals()
        thermalText.text = thermal.first
        val stat = StatFs(filesDir.absolutePath)
        val freeGb = stat.availableBytes / 1024.0 / 1024 / 1024
        val totalStorage = stat.totalBytes / 1024.0 / 1024 / 1024
        storageText.text = String.format(Locale.US, "%.1f ГБ свободно из %.1f ГБ", freeGb, totalStorage)
        val tips = mutableListOf<String>()
        if (pct in 0..25) tips += "Низкий заряд батареи."
        if (temp >= 40) tips += "Батарея нагрета до " + String.format(Locale.US, "%.1f°C", temp) + ". Снизь нагрузку и дай телефону остыть."
        if (thermal.second >= 65.0) tips += "Датчик CPU/SoC показывает высокую температуру. Уменьши нагрузку и дай устройству остыть."
        if (mi.lowMemory) tips += "Android сообщает о нехватке памяти."
        if (freeGb < 10) tips += "Мало свободного места."
        if (cpu < 0) tips += "Общая загрузка CPU недоступна: OriginOS закрывает /proc/stat."
        if (tips.isEmpty()) tips += "По доступным данным критичных признаков нет."
        adviceText.text = tips.joinToString("\n\n")
    }

    private fun readCpuTimes(): Pair<Long, Long>? = try {
        val parts = File("/proc/stat").readLines().first().trim().split(Regex("\\s+"))
        val values = parts.drop(1).map { it.toLong() }
        Pair(values.sum(), values.getOrElse(3) { 0L } + values.getOrElse(4) { 0L })
    } catch (_: Exception) { null }

    private fun readCpuFrequencies(): String {
        val values = mutableListOf<Long>()
        val policyDir = File("/sys/devices/system/cpu/cpufreq")
        policyDir.listFiles()?.filter { it.name.startsWith("policy") }?.forEach { dir ->
            readLong(File(dir, "scaling_cur_freq"))?.let { values += it / 1000 }
        }
        if (values.isEmpty()) for (i in 0..15) {
            readLong(File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq"))?.let { values += it / 1000 }
        }
        return if (values.isEmpty()) "Недоступно" else values.distinct().sortedDescending().joinToString(" / ") { "$it" } + " МГц"
    }

    private fun readGpuFrequency(): String {
        val roots = listOf(File("/sys/class/devfreq"), File("/sys/devices/platform"))
        val found = mutableListOf<Long>()
        roots.forEach { root ->
            root.listFiles()?.forEach { dir ->
                val name = (dir.name + " " + try { File(dir, "name").readText().trim() } catch (_: Exception) { "" }).lowercase()
                if (name.contains("gpu") || name.contains("mali") || name.contains("ged")) {
                    readLong(File(dir, "cur_freq"))?.let { found += if (it > 100000L) it / 1000 else it }
                }
            }
        }
        return found.maxOrNull()?.let { "$it МГц" } ?: "Недоступно"
    }

    private fun readThermals(): Pair<String, Double> {
        val root = File("/sys/class/thermal")
        val readings = mutableListOf<Pair<String, Double>>()
        root.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.forEach { zone ->
            val type = try { File(zone, "type").readText().trim() } catch (_: Exception) { "" }
            val raw = readLong(File(zone, "temp")) ?: return@forEach
            val c = when { raw > 100000 -> raw / 1000.0; raw > 1000 -> raw / 1000.0; else -> raw.toDouble() }
            if (c in 0.0..120.0 && (type.contains("cpu", true) || type.contains("soc", true) || type.contains("gpu", true))) {
                readings += (type.ifBlank { zone.name }) to c
            }
        }
        if (readings.isEmpty()) return "CPU / SoC: недоступно" to -1.0
        val selected = readings.sortedByDescending { it.second }.take(4)
        val max = selected.maxOf { it.second }
        return selected.joinToString("\n") { (name, c) -> "$name: " + String.format(Locale.US, "%.1f°C", c) } to max
    }

    private fun readLong(file: File): Long? = try { if (file.canRead()) file.readText().trim().toLongOrNull() else null } catch (_: Exception) { null }

    private fun actionButton(label: String, action: () -> Unit): View = TextView(this).apply {
        text = "$label   ›"; textSize = 14f; setTextColor(white); gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), 0, dp(15), 0); background = rounded(panel, 13); isClickable = true; isFocusable = true
        setOnClickListener { action() }; layoutParams = LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(8) }
    }
    private fun openSetting(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {} }
    }
    private fun metricCard() = TextView(this).apply { text = "Считывание…"; textSize = 18f; setTextColor(white); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private fun wrapCard(title: String, value: TextView): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(9), dp(11)); background = rounded(panel, 15)
        addView(text(title, 10, secondary, true)); addView(value.apply { setPadding(0, dp(9), 0, 0) })
        layoutParams = LinearLayout.LayoutParams(0, dp(100), 1f).apply { setMargins(0, 0, dp(7), dp(7)) }
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
