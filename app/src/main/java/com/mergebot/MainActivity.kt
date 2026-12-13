package com.mergebot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

        fun text(t: String, size: Float = 15f) = TextView(this).apply { text = t; textSize = size; setPadding(0, pad / 2, 0, pad / 2) }
        fun button(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }

        col.addView(text("MergeBot", 26f))
        col.addView(text("Auto-merger for any merge game. Runs fully on your phone: free, no internet, no API keys."))
        col.addView(text(
            "SETUP\n" +
            "1. Tap the button below, find MergeBot in Accessibility (Downloaded apps) and turn it ON.\n" +
            "   If it is greyed out: App info > ⋮ menu > Allow restricted settings.\n" +
            "2. Open your game. A small MergeBot panel floats on top (drag it by its title; LONG-PRESS the title to close it).\n" +
            "3. Tap Set board, then tap the CENTRE of the TOP-LEFT slot and the CENTRE of the BOTTOM-RIGHT slot. Rows and columns are detected for you (if it guesses wrong, long-press Set board to fix them).\n" +
            "4. Optional: tap Set buy, then tap the game's buy/spawn button. Once set, the bot buys by itself whenever nothing can be merged (long-press Set buy to clear it).\n" +
            "5. Press ON. That's it: it merges every pair it finds and buys new items when there is nothing to merge. After Set board the panel only shows inside this game, and the bot pauses by itself if you leave the game.\n\n" +
            "The status line under the title shows what it is doing, and when it is stuck it shows the closest match it found."
        ))
        col.addView(button("1) Open Accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(button("App info (restricted settings)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        col.addView(button("Show panel everywhere (reset game)") {
            val s = AutoMergeService.instance
            if (s == null) Toast.makeText(this, "Turn the MergeBot accessibility service on first", Toast.LENGTH_LONG).show()
            else s.resetGame()
        })
        setContentView(ScrollView(this).apply {
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }
}
