package com.achraf.beastbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class BotService : AccessibilityService() {

    companion object {
        var instance: BotService? = null
        const val PREFS = "cfg"
        val STEPS = listOf("open_coords", "field_x", "field_y", "go_btn", "tap_beast", "attack_btn", "deploy_btn")
        val KEYS = (0..9).map { "key$it" }
    }

    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var busy = false
    private var wm: WindowManager? = null
    private var playBtn: TextView? = null
    private val calibViews = mutableListOf<View>()

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showPlayButton()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { running = false }

    override fun onDestroy() {
        running = false
        stopCalibration()
        try { playBtn?.let { wm?.removeView(it) } } catch (_: Exception) {}
        instance = null
        super.onDestroy()
    }

    // ---------- overlay helpers ----------
    private fun overlayParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun toast(t: String) = ui.post { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }

    private fun showPlayButton() {
        val tv = TextView(this).apply {
            text = "▶"; textSize = 24f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setBackgroundColor(0xCC1E88E5.toInt())
            setOnClickListener { toggle() }
        }
        val lp = overlayParams(130, 130).apply { x = 0; y = 500 }
        wm?.addView(tv, lp)
        playBtn = tv
    }

    private fun refreshButton() = ui.post {
        playBtn?.text = if (running) "■" else "▶"
        playBtn?.setBackgroundColor(if (running) 0xCCE53935.toInt() else 0xCC1E88E5.toInt())
    }

    // ---------- bot ----------
    fun toggle() {
        if (running) { running = false; refreshButton(); return }
        if (busy) { toast("Arret en cours, reessaie dans 1 seconde"); return }
        running = true
        busy = true
        refreshButton()
        thread {
            try { runLoop() } finally { running = false; busy = false; refreshButton() }
        }
    }

    private fun pos(name: String): Pair<Float, Float>? {
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!p.contains("$name.x")) return null
        return Pair(p.getFloat("$name.x", 0f), p.getFloat("$name.y", 0f))
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 40))
            .build()
        dispatchGesture(g, null, null)
    }

    private fun tapStep(name: String) { pos(name)?.let { tap(it.first, it.second) } }

    /** Sleep that returns early when the bot is stopped. */
    private fun pause(ms: Long) {
        var t = 0L
        while (running && t < ms) {
            val d = minOf(100L, ms - t)
            Thread.sleep(d)
            t += d
        }
    }

    private fun typeDigits(s: String, delay: Long) {
        for (c in s) {
            if (!running) return
            tapStep("key$c")
            pause(maxOf(delay / 2, 100L))
        }
    }

    private fun runLoop() {
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        val targets = (p.getString("targets", "") ?: "").trim().split(Regex("\\s+"))
            .filter { it.contains(",") }
            .map { t ->
                val a = t.split(",")
                Pair(a[0].filter { it.isDigit() }, a[1].filter { it.isDigit() })
            }
            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
        val missing = (STEPS + KEYS).filter { pos(it) == null }
        if (targets.isEmpty()) { toast("Aucune coordonnee de bete (ouvre l'app BeastBot)"); return }
        if (missing.isNotEmpty()) { toast("Calibrage incomplet : $missing"); return }

        val delay = p.getLong("delay", 350L)
        val march = p.getLong("march", 25000L)
        var i = 0
        while (running) {
            val (tx, ty) = targets[i % targets.size]
            i++
            tapStep("open_coords"); pause(delay)
            tapStep("field_x"); pause(delay); typeDigits(tx, delay)
            tapStep("field_y"); pause(delay); typeDigits(ty, delay)
            tapStep("go_btn"); pause(delay * 2)
            tapStep("tap_beast"); pause(delay)
            tapStep("attack_btn"); pause(delay)
            tapStep("deploy_btn")
            pause(march)
        }
    }

    // ---------- calibration (draggable cross + OK) ----------
    fun stopCalibration() {
        for (v in calibViews) { try { wm?.removeView(v) } catch (_: Exception) {} }
        calibViews.clear()
    }

    fun startCalibration() {
        stopCalibration()
        running = false
        val names = STEPS + KEYS
        var idx = 0
        val size = 100

        val marker = TextView(this).apply {
            text = "+"; textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x88E53935.toInt())
                setStroke(5, Color.WHITE)
            }
        }
        val mlp = overlayParams(size, size).apply { x = 400; y = 900 }
        marker.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = mlp.x; startY = mlp.y }
                    MotionEvent.ACTION_MOVE -> {
                        mlp.x = startX + (e.rawX - downX).toInt()
                        mlp.y = startY + (e.rawY - downY).toInt()
                        wm?.updateViewLayout(marker, mlp)
                    }
                }
                return true
            }
        })

        val label = TextView(this).apply { setTextColor(Color.WHITE); textSize = 15f; setPadding(20, 10, 20, 10) }
        val ok = Button(this).apply { text = "OK" }
        val quit = Button(this).apply { text = "Quitter" }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(ok); addView(quit) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xEE222222.toInt())
            addView(label); addView(row)
        }
        val plp = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
            .apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 150 }

        fun showLabel() {
            label.text = "Etape ${idx + 1}/${names.size} : mets la croix sur « ${names[idx]} » puis OK"
        }
        ok.setOnClickListener {
            val loc = IntArray(2)
            marker.getLocationOnScreen(loc)
            val cx = loc[0] + size / 2f
            val cy = loc[1] + size / 2f
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putFloat("${names[idx]}.x", cx).putFloat("${names[idx]}.y", cy).apply()
            idx++
            if (idx >= names.size) { toast("Calibrage termine"); stopCalibration() } else showLabel()
        }
        quit.setOnClickListener { stopCalibration() }

        showLabel()
        wm?.addView(marker, mlp)
        wm?.addView(panel, plp)
        calibViews.add(marker)
        calibViews.add(panel)
    }
}
