package site.franky.naiwapet

import android.Manifest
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
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var startBtn: Button
    private val sizeButtons = ArrayList<Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (20 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        col.addView(title("奶蛙桌宠"))
        col.addView(body("一只会自己走、自己爬墙、掉下来还会摔懵的奶蛙。"))

        status = body("")
        status.setPadding(0, pad / 2, 0, pad / 2)
        col.addView(status)

        col.addView(primaryButton("① 授予悬浮窗权限") { openOverlaySettings() })

        col.addView(body("② 多大一只").apply { setPadding(0, pad, 0, pad / 3) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        Prefs.LABELS.forEachIndexed { i, label ->
            val b = Button(this).apply {
                text = label
                setOnClickListener { pickSize(i) }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (i > 0) lp.marginStart = (8 * resources.displayMetrics.density).toInt()
            row.addView(b, lp)
            sizeButtons.add(b)
        }
        col.addView(row)

        startBtn = primaryButton("③ 放出来") { togglePet() }
        startBtn.setPadding(0, pad, 0, 0)
        col.addView(startBtn)

        col.addView(
            body(
                "如果放出来之后看不见，检查一下系统的额外开关：\n" +
                    "· 小米 / Redmi：设置 → 应用设置 → 权限管理 → 显示悬浮窗 + 后台弹出界面\n" +
                    "· OPPO / 一加 / realme：悬浮窗 + 允许后台运行\n" +
                    "· vivo / iQOO：悬浮窗 + 后台高耗电\n" +
                    "· 华为 / 荣耀：悬浮窗 + 应用启动管理 → 手动管理"
            ).apply { setPadding(0, pad, 0, 0) }
        )

        setContentView(ScrollView(this).apply { addView(col) })
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val ok = Settings.canDrawOverlays(this)
        status.text = if (ok) "悬浮窗权限：已开启 ✓" else "悬浮窗权限：还没给（点下面第 ① 步）"
        status.setTextColor(if (ok) 0xFF2E7D32.toInt() else 0xFFC62828.toInt())
        sizeButtons.forEachIndexed { i, b ->
            val on = i == Prefs.index(this)
            b.alpha = if (on) 1f else 0.45f
            b.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        startBtn.text = if (OverlayService.isRunning) "收工（让奶蛙回家）" else "③ 放出来"
    }

    private fun pickSize(i: Int) {
        Prefs.setRatio(this, Prefs.OPTIONS[i])
        refresh()
        if (OverlayService.isRunning) {
            stopService(Intent(this, OverlayService::class.java))
            startPet()
            Toast.makeText(this, "换好大小了", Toast.LENGTH_SHORT).show()
        }
    }

    private fun togglePet() {
        if (OverlayService.isRunning) {
            stopService(Intent(this, OverlayService::class.java))
            refresh()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先给悬浮窗权限", Toast.LENGTH_SHORT).show()
            openOverlaySettings()
            return
        }
        startPet()
    }

    private fun startPet() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val i = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        startBtn.postDelayed({ refresh() }, 400)
    }

    private fun openOverlaySettings() {
        val i = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        try {
            startActivity(i)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    // ── 简陋的 UI 构造（不引 androidx，少一层依赖）───────────────

    private fun title(t: String) = TextView(this).apply {
        text = t
        textSize = 24f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(0xFF1A1A1A.toInt())
    }

    private fun body(t: String) = TextView(this).apply {
        text = t
        textSize = 14f
        setTextColor(0xFF444444.toInt())
        setLineSpacing(6f, 1f)
    }

    private fun primaryButton(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        textSize = 16f
        setOnClickListener { onClick() }
        background = GradientDrawable().apply {
            cornerRadius = 18f * resources.displayMetrics.density
            setColor(0xFFFFCE33.toInt())
        }
        setTextColor(0xFF1A1A1A.toInt())
        gravity = Gravity.CENTER
        setPadding(0, 14, 0, 14)
    }
}
