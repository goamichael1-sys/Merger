package com.mergebot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * One service does everything: floating panel (accessibility overlay), screenshots
 * (AccessibilityService.takeScreenshot) and drag/tap gestures (dispatchGesture).
 * No MediaProjection, no overlay permission, no network.
 */
class AutoMergeService : AccessibilityService() {

    companion object { var instance: AutoMergeService? = null }

    private lateinit var wm: WindowManager
    private lateinit var cfg: Cfg
    private lateinit var ui: Context
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()

    private var panel: View? = null
    private var body: LinearLayout? = null
    private var status: TextView? = null
    private var startBtn: Button? = null
    private var rowsTv: TextView? = null
    private var colsTv: TextView? = null
    private var tolTv: TextView? = null
    private var buyBtn: Button? = null
    private var curPkg = ""              // app currently in the foreground
    private var dismissed = false        // long-press close
    private var pausedByLeave = false    // bot was running when the game left the foreground

    // loop state
    private var running = false
    private var idle = 0
    private var prevSigs: Array<FloatArray?>? = null
    private var lastAction = 0           // 0 none, 1 merge, 2 buy
    private var lastPair = -1
    private var buyFails = 0
    private val failed = HashSet<Int>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == curPkg) return
        curPkg = pkg
        val game = cfg.gamePkg
        if (game.isNotEmpty()) {
            if (pkg != game) {
                dismissed = false                       // bubble comes back next time you enter the game
                if (running) { pausedByLeave = true; stop("Paused: left the game") }
            } else if (pausedByLeave) {                 // e.g. an ad closed → carry on
                pausedByLeave = false
                if (cfg.boardReady) start()
            }
        }
        updateVisibility()
    }

    private fun updateVisibility() {
        val game = cfg.gamePkg
        val show = !dismissed && (game.isEmpty() || curPkg == game)
        panel?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun refreshOnOff() {
        startBtn?.apply {
            text = if (running) "● ON" else "○ OFF"
            setTextColor(Color.WHITE)
            setBackgroundColor(if (running) 0xFF2E7D32.toInt() else 0xFF616161.toInt())
        }
    }

    /** Called from the app screen: forget the game so the panel shows everywhere until you set the board again. */
    fun resetGame() { cfg.gamePkg = ""; dismissed = false; showPanel() }

    private fun closePanel() {
        if (running) stop("Stopped")
        pausedByLeave = false
        dismissed = true
        updateVisibility()
        toast("MergeBot hidden. It comes back next time you open the game.")
    }
    override fun onInterrupt() {}

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        cfg = Cfg(this)
        ui = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        showPanel()
    }

    override fun onDestroy() {
        running = false
        removePanel()
        instance = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(t: String, f: () -> Unit) = Button(ui).apply {
        text = t; textSize = 11f; isAllCaps = false
        minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
        setPadding(dp(8), dp(4), dp(8), dp(4))
        setOnClickListener { f() }
    }

    private fun label(t: String) = TextView(ui).apply { text = t; textSize = 12f; setTextColor(Color.WHITE); setPadding(dp(4), 0, dp(4), 0) }

    private fun row(vararg v: View) = LinearLayout(ui).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        v.forEach { addView(it) }
    }

    fun showPanel() {
        dismissed = false
        removePanel()
        val root = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC202020.toInt())
            setPadding(dp(6), dp(4), dp(6), dp(6))
        }
        val title = label("≡ MergeBot").apply { textSize = 13f }
        val toggle = btn("▾") { body?.visibility = if (body?.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        val header = row(title, toggle)
        root.addView(header)

        rowsTv = label("${cfg.rows}"); colsTv = label("${cfg.cols}"); tolTv = label("%.1f".format(cfg.tol))
        status = label("Ready").apply { textSize = 11f }
        startBtn = btn("") { if (running) { pausedByLeave = false; stop("Stopped") } else start() }
        refreshOnOff()
        header.addView(startBtn, 1)   // ON/OFF stays visible even when the panel is collapsed
        buyBtn = btn(if (cfg.autoBuy) "Auto-buy: ON" else "Auto-buy: OFF") {
            cfg.autoBuy = !cfg.autoBuy; buyBtn?.text = if (cfg.autoBuy) "Auto-buy: ON" else "Auto-buy: OFF"
        }

        val b = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL }
        b.addView(row(btn("Set board") { setBoard() }, btn("Set buy") { setBuy() }))
        b.addView(row(label("Rows"), btn("−") { cfg.rows = (cfg.rows - 1).coerceAtLeast(1); rowsTv?.text = "${cfg.rows}" },
            rowsTv!!, btn("+") { cfg.rows = (cfg.rows + 1).coerceAtMost(12); rowsTv?.text = "${cfg.rows}" }))
        b.addView(row(label("Cols"), btn("−") { cfg.cols = (cfg.cols - 1).coerceAtLeast(1); colsTv?.text = "${cfg.cols}" },
            colsTv!!, btn("+") { cfg.cols = (cfg.cols + 1).coerceAtMost(12); colsTv?.text = "${cfg.cols}" }))
        b.addView(row(label("Tol"), btn("−") { cfg.tol = (cfg.tol - 0.5f).coerceAtLeast(1f); tolTv?.text = "%.1f".format(cfg.tol) },
            tolTv!!, btn("+") { cfg.tol = (cfg.tol + 0.5f).coerceAtMost(15f); tolTv?.text = "%.1f".format(cfg.tol) }))
        b.addView(row(buyBtn!!))
        b.addView(status)
        body = b
        root.addView(b)

        // drag the panel by its title
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = dp(90) }
        val slop = dp(10)
        var moved = false
        val longPress = Runnable { if (!moved) closePanel() }
        title.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false; main.postDelayed(longPress, 700) }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - dx) > slop || abs(e.rawY - dy) > slop) { moved = true; main.removeCallbacks(longPress) }
                    if (moved) { lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt(); wm.updateViewLayout(root, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> main.removeCallbacks(longPress)
            }
            true
        }
        wm.addView(root, lp)
        panel = root
        updateVisibility()
    }

    private fun removePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
    }

    private fun setStatus(t: String) { status?.text = t }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    /** Full-screen transparent layer that records the next [prompts.size] taps. */
    private fun pickPoints(prompts: List<String>, done: (List<PointF>) -> Unit) {
        val pts = ArrayList<PointF>()
        val tv = TextView(ui).apply {
            text = prompts[0]; textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setBackgroundColor(0xAA000000.toInt()); setPadding(dp(12), dp(40), dp(12), dp(12))
        }
        val layer = FrameLayout(ui).apply {
            setBackgroundColor(0x22000000)
            addView(tv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        }
        layer.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                pts.add(PointF(e.rawX, e.rawY))
                if (pts.size >= prompts.size) {
                    try { wm.removeView(layer) } catch (_: Exception) {}
                    done(pts)
                } else tv.text = prompts[pts.size]
            }
            true
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        wm.addView(layer, lp)
    }

    private fun setBoard() {
        if (running) stop("Stopped")
        pickPoints(listOf(
            "Tap the CENTRE of the TOP-LEFT slot of the board",
            "Now tap the CENTRE of the BOTTOM-RIGHT slot"
        )) { p ->
            cfg.x1 = p[0].x; cfg.y1 = p[0].y; cfg.x2 = p[1].x; cfg.y2 = p[1].y
            if (curPkg.isNotEmpty()) cfg.gamePkg = curPkg     // panel now only shows in this game
            setStatus("Board saved (${cfg.rows}×${cfg.cols})")
        }
    }

    private fun setBuy() {
        if (running) stop("Stopped")
        pickPoints(listOf("Tap the game's BUY / spawn-new-item button")) { p ->
            cfg.buyX = p[0].x; cfg.buyY = p[0].y
            setStatus("Buy button saved")
        }
    }

    // ------------------------------------------------------------------ main loop

    private fun start() {
        if (!cfg.boardReady) { toast("Tap Set board first"); return }
        running = true; idle = 0; prevSigs = null; lastAction = 0; buyFails = 0; failed.clear()
        refreshOnOff(); setStatus("Running…")
        loopSoon(300)
    }

    private fun stop(msg: String) {
        running = false
        refreshOnOff(); setStatus(msg)
    }

    private fun loopSoon(delay: Long) { main.postDelayed({ if (running) capture() }, delay) }

    private fun capture() {
        val screen = wm.maximumWindowMetrics.bounds
        val sw = screen.width().toFloat(); val sh = screen.height().toFloat()
        takeScreenshot(Display.DEFAULT_DISPLAY, exec, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                val hb = r.hardwareBuffer
                val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                hb.close()
                if (bmp == null) { main.post { loopSoon(800) }; return }
                val board = analyse(bmp, bmp.width / sw, bmp.height / sh)
                bmp.recycle()
                main.post { if (running) act(board) }
            }
            override fun onFailure(errorCode: Int) { main.post { loopSoon(1000) } }
        })
    }

    private fun slotCentre(r: Int, c: Int): PointF {
        val px = if (cfg.cols > 1) (cfg.x2 - cfg.x1) / (cfg.cols - 1) else 0f
        val py = if (cfg.rows > 1) (cfg.y2 - cfg.y1) / (cfg.rows - 1) else 0f
        return PointF(cfg.x1 + c * px, cfg.y1 + r * py)
    }

    private fun analyse(bmp: Bitmap, sx: Float, sy: Float): Board {
        val rows = cfg.rows; val cols = cfg.cols
        val px = if (cols > 1) abs(cfg.x2 - cfg.x1) / (cols - 1) else 160f
        val py = if (rows > 1) abs(cfg.y2 - cfg.y1) / (rows - 1) else 160f
        val hx = (px * 0.45f * sx).toInt().coerceAtLeast(8)
        val hy = (py * 0.45f * sy).toInt().coerceAtLeast(8)
        val board = Board(rows * cols)
        for (r in 0 until rows) for (c in 0 until cols) {
            val p = slotCentre(r, c)
            board.sigs[r * cols + c] = Matcher.signature(bmp, (p.x * sx).toInt(), (p.y * sy).toInt(), hx, hy)
        }
        Matcher.classify(board)
        return board
    }

    private fun act(board: Board) {
        val n = board.n; val cols = cfg.cols
        val prev = prevSigs
        if (prev != null && prev.size == n) {
            val changed = (0 until n).any { prev[it] != null && board.sigs[it] != null && Matcher.dist(prev[it]!!, board.sigs[it]!!) > 4f }
            when (lastAction) {
                1 -> if (changed) failed.clear() else failed.add(lastPair)   // merge did nothing → don't retry this pair
                2 -> if (changed) buyFails = 0 else buyFails++
            }
        }
        prevSigs = Array(n) { board.sigs[it] }
        lastAction = 0

        val pair = Matcher.findPair(board, cfg.tol, failed)
        if (pair != null) {
            val a = slotCentre(pair[0] / cols, pair[0] % cols)
            val b = slotCentre(pair[1] / cols, pair[1] % cols)
            lastAction = 1; lastPair = pair[0] * 64 + pair[1]; idle = 0
            setStatus("Merging ${pair[0] + 1} → ${pair[1] + 1}")
            // drag the second one onto the first
            drag(b, a) { loopSoon(900) }
            return
        }
        if (cfg.autoBuy && cfg.buyReady && buyFails < 3 && board.empty.any { it }) {
            lastAction = 2; idle = 0
            setStatus("Buying new item")
            tap(PointF(cfg.buyX, cfg.buyY)) { loopSoon(1000) }
            return
        }
        idle++
        if (idle >= 12) stop("Nothing left to do (board full / no pairs)")
        else { setStatus("Waiting… ($idle)"); loopSoon(700) }
    }

    // ------------------------------------------------------------------ gestures

    private fun drag(from: PointF, to: PointF, done: () -> Unit) {
        val path = Path().apply { moveTo(from.x, from.y); lineTo(to.x, to.y) }
        gesture(path, 450, done)
    }

    private fun tap(p: PointF, done: () -> Unit) {
        val path = Path().apply { moveTo(p.x, p.y) }
        gesture(path, 60, done)
    }

    private fun gesture(path: Path, ms: Long, done: () -> Unit) {
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { done() }
            override fun onCancelled(d: GestureDescription?) { done() }
        }, null)
        if (!ok) done()
    }
}
