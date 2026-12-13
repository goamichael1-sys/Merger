package com.mergebot

import android.content.Context

/** Saved calibration + settings (stored on the phone only). */
class Cfg(ctx: Context) {
    private val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    // centre of the TOP-LEFT slot and centre of the BOTTOM-RIGHT slot, in screen pixels
    var x1: Float get() = sp.getFloat("x1", -1f); set(v) { sp.edit().putFloat("x1", v).apply() }
    var y1: Float get() = sp.getFloat("y1", -1f); set(v) { sp.edit().putFloat("y1", v).apply() }
    var x2: Float get() = sp.getFloat("x2", -1f); set(v) { sp.edit().putFloat("x2", v).apply() }
    var y2: Float get() = sp.getFloat("y2", -1f); set(v) { sp.edit().putFloat("y2", v).apply() }

    // the "buy / spawn new item" button
    var buyX: Float get() = sp.getFloat("bx", -1f); set(v) { sp.edit().putFloat("bx", v).apply() }
    var buyY: Float get() = sp.getFloat("by", -1f); set(v) { sp.edit().putFloat("by", v).apply() }

    var rows: Int get() = sp.getInt("rows", 5); set(v) { sp.edit().putInt("rows", v).apply() }
    var cols: Int get() = sp.getInt("cols", 3); set(v) { sp.edit().putInt("cols", v).apply() }

    /** Max average colour difference (0-255) for two slots to count as "the same item". */
    var tol: Float get() = sp.getFloat("tol", 3.5f); set(v) { sp.edit().putFloat("tol", v).apply() }
    var autoBuy: Boolean get() = sp.getBoolean("autoBuy", true); set(v) { sp.edit().putBoolean("autoBuy", v).apply() }

    /** Package name of the game; the panel only appears while this app is in the foreground. */
    var gamePkg: String get() = sp.getString("game", "") ?: ""; set(v) { sp.edit().putString("game", v).apply() }

    val boardReady get() = x1 >= 0 && y1 >= 0 && x2 >= 0 && y2 >= 0
    val buyReady get() = buyX >= 0 && buyY >= 0
}
