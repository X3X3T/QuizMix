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
    private lateinit var brightnessLabel: TextView
    private lateinit var autoBrightness: Switch
    private var previousCpu = readCpuTimes()
    private var changing = false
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

        content.addView(text("VIVO TUNER  •  0.2", 13, accent, true))
        content.addView(text("Управление системой", 27, white, true).apply { setPadding(0, dp(4), 0, dp(5)) })
        content.addView(text("Профили и реальные настройки OriginOS", 13, secondary, false))
        content.addView(space(18))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cpuText = metricCard(); ramText = metricCard()
        row1.addView(wrapCard("ЗАГРУЗКА CPU", cpuText), LinearLayout.LayoutParams(0, dp(108), 1f))
        row1.addView(wrapCard("ИСПОЛЬЗОВАНО ОЗУ", ramText), LinearLayout.LayoutParams(0, dp(108), 1f))
        content.addView(row1)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        batteryText = metricCard(); freqText = metricCard()
        row2.addView(wrapCard("БАТАРЕЯ", batteryText), LinearLayout.LayoutParams(0, dp(108), 1f))
        row2.addView(wrapCard("ЧАСТОТА CPU", freqText), LinearLayout.LayoutParams(0, dp(108), 1f))
        content.addView(row2)
        storageText = metricCard()
        content.addView(wrapCard("ХРАНИЛИЩЕ", storageText))
        content.addView(space(20))

        content.addView(text("ПРОФИЛИ", 13, accent, true))
        content.addView(text("Одно нажатие меняет яркость и время до выключения экрана. Частоты процессора не разгоняются.", 13, secondary, false).apply { setPadding(0, dp(7), 0, dp(12)) })
        content.addView(actionButton("Экономичный  •  30% яркости / 30 сек") { applyProfile(77, 30000, "Экономичный") })
        content.addView(actionButton("Сбалансированный  •  55% яркости / 1 мин") { applyProfile(140, 60000, "Сбалансированный") })
        content.addView(actionButton("Производительный  •  80% яркости / 5 мин") { applyProfile(204, 300000, "Производительный") })
        content.addView(space(14))

        content.addView(text("РУЧНАЯ НАСТРОЙКА ЭКРАНА", 13, accent, true))
        content.addView(text("Яркость", 14, white, true).apply { setPadding(0, dp(12), 0, dp(3)) })
        brightnessLabel = text("Текущее значение", 12, secondary, false)
        content.addView(brightnessLabel)
        val seek = SeekBar(this).apply {
            max = 255
            progress = currentBrightness()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    brightnessLabel.text = "Яркость: " + (value * 100 / 255) + "%"
                    if (fromUser && !changing) writeBrightness(value)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        content.addView(seek)
        autoBrightness = Switch(this).apply {
            text = "Автояркость"
            setTextColor(white)
            setOnCheckedChangeListener { _, checked -> if (!changing) setAutoBrightness(checked) }
        }
        content.addView(autoBrightness)
        content.addView(space(8))
        content.addView(actionButton("Настройки частоты экрана") { openSetting(Intent(Settings.ACTION_DISPLAY_SETTINGS)) })
        content.addView(actionButton("Режим энергосбережения") { openSetting(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) })
        content.addView(actionButton("Расход батареи приложениями") { openSetting(Intent(Settings.ACTION_POWER_USAGE_SUMMARY)) })
        content.addView(actionButton("Управление приложениями") { openSetting(Intent(Settings.ACTION_APPLICATION_SETTINGS)) })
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
        content.addView(text("Если Android блокирует /proc/stat, общая загрузка CPU не отображается. Частота считывается отдельно. Приложение не имеет root и не меняет параметры ядра.", 11, secondary, false))
        content.addView(space(10))
        content.addView(text("Для управления яркостью нужно разрешить изменение системных настроек. Данные не отправляются.", 11, secondary, false))
        setContentView(root)
        syncScreenControls(seek)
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
        freqText.text = readMaxFrequency()?.let { "$it МГц" } ?: "Недоступно"
        val stat = StatFs(filesDir.absolutePath)
        val freeGb = stat.availableBytes / 1024.0 / 1024 / 1024
        val totalStorage = stat.totalBytes / 1024.0 / 1024 / 1024
        storageText.text = String.format(Locale.US, "%.1f ГБ свободно из %.1f ГБ", freeGb, totalStorage)
        val tips = mutableListOf<String>()
        if (pct in 0..25) tips += "Низкий заряд батареи."
        if (temp >= 40) tips += "Батарея нагрета до " + String.format(Locale.US, "%.1f°C", temp) + ". Снизь нагрузку и дай телефону остыть."
        if (mi.lowMemory) tips += "Android сообщает о нехватке памяти."
        if (freeGb < 10) tips += "Мало свободного места."
        if (cpu < 0) tips += "Загрузка CPU недоступна: OriginOS ограничивает чтение системной статистики."
        if (tips.isEmpty()) tips += "По доступным данным критичных признаков нет."
        adviceText.text = tips.joinToString("\n\n")
    }

    private fun applyProfile(brightness: Int, timeout: Int, name: String) {
        if (!Settings.System.canWrite(this)) {
            Toast.makeText(this, "Разреши изменение системных настроек", Toast.LENGTH_LONG).show()
            requestWriteSettings(); return
        }
        try {
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightness)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeout)
            Toast.makeText(this, "Профиль «$name» применён", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) { Toast.makeText(this, "OriginOS не разрешила применить профиль", Toast.LENGTH_LONG).show() }
    }

    private fun writeBrightness(value: Int) {
        if (!Settings.System.canWrite(this)) { requestWriteSettings(); return }
        try {
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(1, 255))
        } catch (_: Exception) {}
    }

    private fun setAutoBrightness(enabled: Boolean) {
        if (!Settings.System.canWrite(this)) { requestWriteSettings(); return }
        try { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, if (enabled) 1 else 0) } catch (_: Exception) {}
    }

    private fun requestWriteSettings() {
        try { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
        catch (_: Exception) { openSetting(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun currentBrightness(): Int = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS).coerceIn(0, 255) } catch (_: Exception) { 128 }

    private fun syncScreenControls(seek: SeekBar) {
        changing = true
        seek.progress = currentBrightness()
        brightnessLabel.text = "Яркость: " + (seek.progress * 100 / 255) + "%"
        autoBrightness.isChecked = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == 1 } catch (_: Exception) { false }
        changing = false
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

    private fun metricCard() = TextView(this).apply { text = "Считывание…"; textSize = 19f; setTextColor(white); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private fun wrapCard(title: String, value: TextView): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(13), dp(10), dp(12)); background = rounded(panel, 15)
        addView(text(title, 11, secondary, true)); addView(value.apply { setPadding(0, dp(10), 0, 0) })
        layoutParams = LinearLayout.LayoutParams(0, dp(108), 1f).apply { setMargins(0, 0, dp(7), dp(7)) }
    }
    private fun actionButton(label: String, action: () -> Unit): View = TextView(this).apply {
        text = "$label   ›"; textSize = 14f; setTextColor(white); gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), 0, dp(15), 0); background = rounded(panel, 13); isClickable = true; isFocusable = true
        setOnClickListener { action() }; layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) }
    }
    private fun openSetting(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {} }
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
