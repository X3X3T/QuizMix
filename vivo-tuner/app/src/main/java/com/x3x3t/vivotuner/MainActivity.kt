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
    private lateinit var freqText: TextView
    private lateinit var adviceText: TextView
    private var previousCpu = readCpuTimes()
    private val bg = Color.rgb(12, 16, 24)
    private val panel = Color.rgb(25, 32, 45)
    private val accent = Color.rgb(116, 159, 255)
    private val secondary = Color.rgb(160, 174, 196)
    private val white = Color.rgb(240, 244, 250)
    private val refresh = object : Runnable {
        override fun run() { updateStats(); handler.postDelayed(this, 2000L) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(text("VIVO TUNER", 13, accent, true))
        content.addView(text("Состояние системы", 27, white, true).apply { setPadding(0, dp(4), 0, dp(5)) })
        content.addView(text("Диагностика и безопасная настройка OriginOS", 13, secondary, false))
        content.addView(space(18))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cpuText = metricCard("CPU")
        ramText = metricCard("ОЗУ")
        row1.addView(wrapCard("CPU", cpuText), LinearLayout.LayoutParams(0, dp(108), 1f))
        row1.addView(wrapCard("ОЗУ", ramText), LinearLayout.LayoutParams(0, dp(108), 1f))
        content.addView(row1)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        batteryText = metricCard("БАТАРЕЯ")
        freqText = metricCard("ЧАСТОТА CPU")
        row2.addView(wrapCard("БАТАРЕЯ", batteryText), LinearLayout.LayoutParams(0, dp(108), 1f))
        row2.addView(wrapCard("ЧАСТОТА CPU", freqText), LinearLayout.LayoutParams(0, dp(108), 1f))
        content.addView(row2)
        storageText = metricCard("ХРАНИЛИЩЕ")
        content.addView(wrapCard("ХРАНИЛИЩЕ", storageText))
        content.addView(space(18))

        content.addView(text("БЕЗОПАСНАЯ ОПТИМИЗАЦИЯ", 13, accent, true))
        content.addView(text("Никакой фиктивной очистки ОЗУ и скрытых твиков. Только диагностика и штатные настройки Android.", 13, secondary, false).apply { setPadding(0, dp(8), 0, dp(12)) })
        adviceText = text("Анализируем состояние…", 14, white, false)
        val adviceBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 16)
            addView(text("РЕКОМЕНДАЦИИ", 12, accent, true))
            addView(adviceText.apply { setPadding(0, dp(8), 0, 0) })
        }
        content.addView(adviceBox)
        content.addView(space(12))
        content.addView(actionButton("Расход батареи приложениями") { openSetting(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) })
        content.addView(actionButton("Управление приложениями") { openSetting(Intent(Settings.ACTION_APPLICATION_SETTINGS)) })
        content.addView(actionButton("Хранилище") { openSetting(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) })
        content.addView(actionButton("Оптимизация батареи") { openSetting(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) })
        content.addView(space(10))
        content.addView(text("Обновление раз в 2 секунды • без фоновой службы • данные остаются на устройстве", 11, secondary, false))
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
        batteryText.text = buildString {
            append(if (pct >= 0) "$pct%" else "—")
            if (temp > 0) append(" • " + String.format(Locale.US, "%.1f°C", temp))
        }

        val mhz = readMaxFrequency()
        freqText.text = mhz?.let { "$it МГц" } ?: "Недоступно"

        val stat = StatFs(filesDir.absolutePath)
        val freeGb = stat.availableBytes / 1024.0 / 1024 / 1024
        val totalStorage = stat.totalBytes / 1024.0 / 1024 / 1024
        storageText.text = String.format(Locale.US, "%.1f ГБ свободно из %.1f ГБ", freeGb, totalStorage)

        val tips = mutableListOf<String>()
        if (pct in 0..25) tips += "• Низкий заряд: проверь статистику расхода батареи."
        if (temp >= 40) tips += "• Батарея нагрета до " + String.format(Locale.US, "%.1f°C", temp) + ". Снизь нагрузку и дай телефону остыть."
        if (mi.lowMemory) tips += "• Android сообщает о нехватке памяти. Проверь тяжёлые приложения."
        if (freeGb < 10) tips += "• Мало свободного места: проверь крупные файлы и кэш."
        if (tips.isEmpty()) tips += "• Критичных признаков по доступным данным нет. Постоянно очищать ОЗУ не требуется."
        adviceText.text = tips.joinToString("\n\n")
    }

    private fun readCpuTimes(): Pair<Long, Long>? = try {
        val parts = File("/proc/stat").readLines().first().trim().split(Regex("\\s+"))
        val values = parts.drop(1).map { it.toLong() }
        Pair(values.sum(), values.getOrElse(3) { 0L } + values.getOrElse(4) { 0L })
    } catch (_: Exception) { null }

    private fun readMaxFrequency(): Long? {
        var maxKhz = 0L
        for (i in 0..15) {
            val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            val value = try { if (f.canRead()) f.readText().trim().toLong() else 0L } catch (_: Exception) { 0L }
            if (value > maxKhz) maxKhz = value
        }
        return if (maxKhz > 0) maxKhz / 1000 else null
    }

    private fun metricCard(name: String) = TextView(this).apply {
        text = "Считывание…"; textSize = 19f; setTextColor(white)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        contentDescription = name
    }

    private fun wrapCard(title: String, value: TextView): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(13), dp(10), dp(12))
        background = rounded(panel, 15)
        addView(text(title, 11, secondary, true))
        addView(value.apply { setPadding(0, dp(10), 0, 0) })
        layoutParams = LinearLayout.LayoutParams(0, dp(108), 1f).apply {
            setMargins(0, 0, dp(7), dp(7))
        }
    }

    private fun actionButton(label: String, action: () -> Unit): View = TextView(this).apply {
        text = "$label   ›"; textSize = 14f; setTextColor(white)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), 0, dp(15), 0)
        background = rounded(panel, 13)
        isClickable = true; isFocusable = true
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) }
    }

    private fun openSetting(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) { }
        }
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
