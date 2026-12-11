package com.example.systemmonitor

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("monitor_settings", MODE_PRIVATE) }
    private val bg = Color.rgb(13, 17, 25)
    private val card = Color.rgb(24, 31, 43)
    private val accent = Color.rgb(104, 151, 255)
    private val muted = Color.rgb(157, 170, 190)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { addView(root) }

        root.addView(TextView(this).apply {
            text = "SYSTEM\nMONITOR"
            textSize = 29f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            letterSpacing = 0.04f
        })
        root.addView(TextView(this).apply {
            text = "Лёгкая статистика поверх любых приложений"
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(18))
        })

        val status = TextView(this).apply {
            text = if (Settings.canDrawOverlays(this@MainActivity)) "● Разрешение выдано" else "● Нужно разрешение поверх окон"
            textSize = 13f
            setTextColor(if (Settings.canDrawOverlays(this@MainActivity)) Color.rgb(105, 220, 155) else Color.rgb(255, 190, 90))
        }
        root.addView(cardBox().apply {
            addView(sectionTitle("Быстрый запуск"))
            addView(status)
            addView(actionButton("Разрешить поверх окон", accent) {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            })
            addView(actionButton("Запустить монитор", Color.rgb(49, 174, 123)) { startMonitor() })
            addView(actionButton("Остановить монитор", Color.rgb(65, 77, 96)) {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
            })
        })

        root.addView(cardBox().apply {
            addView(sectionTitle("Что показывать"))
            addView(settingSwitch("Температура процессора", "show_cpu_temp", true))
            addView(settingSwitch("Занятая оперативная память", "show_ram", true))
            addView(settingSwitch("Температура батареи", "show_battery", true))
            addView(settingSwitch("Частота CPU", "show_freq", true))
            addView(settingSwitch("Активность накопителя", "show_disk", true))
        })

        root.addView(cardBox().apply {
            addView(sectionTitle("Диагностика системы"))
            addView(TextView(this@MainActivity).apply {
                text = "Проверим температурные датчики и доступность счётчиков накопителя (/proc/diskstats, /sys/block)."
                textSize = 12f
                setTextColor(muted)
            })
            val report = TextView(this@MainActivity).apply {
                text = "Пока проверка не запускалась"
                textSize = 12f
                setTextColor(Color.WHITE)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(10), 0, dp(4))
            }
            addView(actionButton("Сканировать датчики", accent) {
                report.text = scanTemperatureSensors()
            })
            addView(report)
            addView(actionButton("Скопировать отчёт", Color.rgb(65, 77, 96)) {
                val clip = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("Thermal diagnostics", report.text))
                Toast.makeText(this@MainActivity, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
            })
        })

        root.addView(cardBox().apply {
            addView(sectionTitle("Частота обновления"))
            addView(TextView(this@MainActivity).apply {
                text = "Чем реже обновление, тем меньше лишней активности"
                textSize = 12f
                setTextColor(muted)
            })
            val group = RadioGroup(this@MainActivity).apply {
                orientation = RadioGroup.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            listOf(1000 to "1 сек", 1500 to "1,5 сек", 3000 to "3 сек").forEach { (ms, label) ->
                val radio = RadioButton(this@MainActivity).apply {
                    text = label
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                    id = ms
                }
                group.addView(radio, RadioGroup.LayoutParams(0, dp(44), 1f))
            }
            group.check(prefs.getInt("refresh_ms", 1500))
            group.setOnCheckedChangeListener { _, checkedId ->
                prefs.edit().putInt("refresh_ms", checkedId).apply()
            }
            addView(group)
        })

        root.addView(cardBox().apply {
            addView(sectionTitle("Прозрачность окна"))
            val value = TextView(this@MainActivity).apply {
                text = "${prefs.getInt("opacity", 94)}%"
                textSize = 13f
                setTextColor(muted)
            }
            addView(value)
            val seek = SeekBar(this@MainActivity).apply {
                max = 50
                progress = (prefs.getInt("opacity", 94) - 50).coerceIn(0, 50)
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    val opacity = progress + 50
                    value.text = "$opacity%"
                    if (fromUser) prefs.edit().putInt("opacity", opacity).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            addView(seek)
        })

        root.addView(TextView(this).apply {
            text = "Окно можно перетаскивать пальцем. FPS игр Android не отдаёт обычным приложениям без специальных системных прав."
            textSize = 12f
            setTextColor(muted)
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        // Permission status is refreshed when the screen is reopened.
    }

    private fun startMonitor() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun cardBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = rounded(card, 20)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(14)
        layoutParams = lp
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setPadding(0, 0, 0, dp(10))
    }

    private fun settingSwitch(label: String, key: String, default: Boolean) = Switch(this).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        isChecked = prefs.getBoolean(key, default)
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        setPadding(0, dp(3), 0, dp(3))
        setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
    }

    private fun actionButton(label: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = rounded(color, 14)
        setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(-1, dp(48))
        lp.topMargin = dp(9)
        layoutParams = lp
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }


    private fun scanTemperatureSensors(): String {
        val out = StringBuilder()
        out.append("SYSTEM MONITOR — SENSOR REPORT\\n")
        out.append("\\nCPU TEMPERATURE TRACE (latest samples):\\n")
        val trace = File(filesDir, "temperature_trace.txt")
        if (trace.exists()) {
            try { out.append(trace.readLines().takeLast(120).joinToString("\\n")).append("\\n") }
            catch (_: Exception) { out.append("(trace unreadable)\\n") }
        } else {
            out.append("(no samples yet; start overlay and reproduce the temperature jump)\\n")
        }
        out.append("Android ").append(Build.VERSION.RELEASE).append(" / SDK ").append(Build.VERSION.SDK_INT).append("\\n\\n")

        fun read(file: File): String? = try {
            if (file.isFile && file.canRead()) file.readText().trim().take(120) else null
        } catch (_: Exception) { null }

        val thermalRoot = File("/sys/class/thermal")
        val zones = thermalRoot.listFiles()?.filter { it.name.startsWith("thermal_zone") }.orEmpty()
        out.append("THERMAL ZONES: ").append(zones.size).append("\\n")
        zones.sortedBy { it.name }.forEach { zone ->
            val type = read(File(zone, "type")) ?: "(type unreadable)"
            val temp = read(File(zone, "temp")) ?: "(temp unreadable)"
            val raw = temp.toDoubleOrNull()
            val c = raw?.let {
                when {
                    it > 1000 -> it / 1000.0
                    it > 100 -> it / 10.0
                    else -> it
                }
            }
            out.append(zone.name).append(" | ").append(type).append(" | ")
            if (c != null && c in -40.0..200.0) out.append(String.format(Locale.US, "%.1f°C", c))
            else out.append(temp)
            out.append("\\n")
        }

        out.append("\\nHWMON SENSORS:\\n")
        val hwmons = File("/sys/class/hwmon").listFiles()?.filter { it.name.startsWith("hwmon") }.orEmpty()
        if (hwmons.isEmpty()) out.append("(none visible)\\n")
        hwmons.sortedBy { it.name }.forEach { hw ->
            out.append(hw.name).append(" name=").append(read(File(hw, "name")) ?: "?").append("\\n")
            hw.listFiles()?.filter { it.name.matches(Regex("temp[0-9]+_input")) }?.sortedBy { it.name }?.forEach { input ->
                val n = input.name.removeSuffix("_input")
                val label = read(File(hw, "${n}_label")) ?: n
                val raw = read(input) ?: "unreadable"
                val c = raw.toDoubleOrNull()?.div(1000.0)
                out.append("  ").append(label).append(" = ")
                if (c != null && c in -40.0..200.0) out.append(String.format(Locale.US, "%.1f°C", c))
                else out.append(raw)
                out.append("\\n")
            }
        }

        out.append("\\nDISK DIAGNOSTICS:\\n")
        val diskFile = File("/proc/diskstats")
        try {
            out.append("/proc/diskstats exists=").append(diskFile.exists()).append(" readable=").append(diskFile.canRead()).append("\\n")
            if (diskFile.canRead()) {
                val diskLines = diskFile.readLines()
                out.append("diskstats rows=").append(diskLines.size).append("\\n")
                diskLines.take(18).forEach { out.append(it.trim()).append("\\n") }
            } else out.append("diskstats: cannot read\\n")
        } catch (e: Exception) {
            out.append("diskstats error: ").append(e.javaClass.simpleName).append(": ").append(e.message ?: "").append("\\n")
        }
        val blockRoot = File("/sys/block")
        try {
            val blocks = blockRoot.listFiles()
            out.append("/sys/block exists=").append(blockRoot.exists()).append(" readable=").append(blockRoot.canRead()).append(" entries=").append(blocks?.joinToString(",") { it.name } ?: "null").append("\\n")
        } catch (e: Exception) {
            out.append("/sys/block error: ").append(e.javaClass.simpleName).append("\\n")
        }
        val classBlock = File("/sys/class/block")
        try {
            val blocks = classBlock.listFiles()
            out.append("/sys/class/block entries=").append(blocks?.joinToString(",") { it.name } ?: "null").append("\\n")
            blocks?.take(24)?.forEach { block ->
                val part = File(block, "partition")
                if (part.exists()) out.append("partition: ").append(block.name).append(" = ").append(read(part) ?: "?").append("\\n")
            }
        } catch (e: Exception) {
            out.append("/sys/class/block error: ").append(e.javaClass.simpleName).append("\\n")
        }
        out.append("\\nNOTE: only readable public sysfs entries are listed; inaccessible vendor interfaces won't appear here.")
        return out.toString()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
