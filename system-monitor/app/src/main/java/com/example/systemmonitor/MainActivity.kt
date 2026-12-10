package com.example.systemmonitor

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        val title = TextView(this).apply {
            text = "System Monitor\n\nЛёгкий плавающий монитор: CPU, RAM, температура батареи и частоты CPU (если доступны).\n\nFPS сторонних игр Android не предоставляет обычным приложениям без специальных системных прав."
            textSize = 17f
        }
        val permission = Button(this).apply { text = "Разрешить отображение поверх окон" }
        val start = Button(this).apply { text = "Запустить монитор" }
        val stop = Button(this).apply { text = "Остановить монитор" }
        layout.addView(title)
        layout.addView(permission)
        layout.addView(start)
        layout.addView(stop)
        setContentView(layout)

        permission.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }
        start.setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                val i = Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            } else {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }
        stop.setOnClickListener { stopService(Intent(this, OverlayService::class.java)) }
    }
}
