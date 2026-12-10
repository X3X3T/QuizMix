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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
