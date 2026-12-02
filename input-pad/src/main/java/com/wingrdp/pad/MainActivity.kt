package com.wingrdp.pad
import androidx.core.content.ContextCompat

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity


class MainActivity : AppCompatActivity() {

    private lateinit var infoView: TextView

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.apply(this)
        super.onCreate(savedInstanceState)

        // If launched on a secondary display, go straight to the pad.
        if (DisplayCompat.displayId(this) != Display.DEFAULT_DISPLAY) {
            startActivity(Intent(this, PadActivity::class.java))
            finish()
            return
        }

        // Keep the launcher visible on the main display. Some devices may not
        // expose the Wing secondary display until it is enabled as a Second Screen
        // app; allowing manual launch avoids a crash-only dead end.
        buildUi()
        refreshDisplayInfo()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.input_bg))
            setPadding(64, 64, 64, 64)
        }

        val title = TextView(this).apply {
            text = getString(R.string.launcher_title)
            textSize = 28f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_strong))
            gravity = Gravity.CENTER
        }

        infoView = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 32)
        }

        val launchButton = Button(this).apply {
            text = getString(R.string.launch_pad)
            setOnClickListener { launchPad() }
        }

        val launchHereButton = Button(this).apply {
            text = getString(R.string.launch_pad_here)
            setOnClickListener { launchPadHere() }
        }

        val hint = TextView(this).apply {
            text = getString(R.string.launcher_hint)
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_hint))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }

        root.addView(title)
        root.addView(infoView)
        root.addView(launchButton)
        root.addView(launchHereButton)
        root.addView(hint)
        setContentView(root)
    }

    private fun refreshDisplayInfo() {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displays = dm.displays
        val secondary = secondaryDisplay()
        val sb = StringBuilder()
        sb.appendLine(getString(R.string.display_count, displays.size))
        for (d in displays) {
            val mark = getString(
                if (d.displayId == Display.DEFAULT_DISPLAY) R.string.display_main
                else R.string.display_secondary
            )
            sb.appendLine(
                getString(
                    R.string.display_info_line,
                    d.displayId,
                    d.mode.physicalWidth,
                    d.mode.physicalHeight,
                    mark,
                )
            )
        }
        if (DisplayCompat.displayId(this) == Display.DEFAULT_DISPLAY) {
            sb.appendLine()
            if (secondary == null) sb.appendLine(getString(R.string.display_missing))
            sb.appendLine(getString(R.string.main_display_warning))
        }
        infoView.text = sb.toString()
    }

    private fun secondaryDisplay(): Display? {
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private fun launchPad() {
        val secondary = secondaryDisplay()
        if (secondary == null) {
            refreshDisplayInfo()
            return
        }
        val intent = Intent(this, PadActivity::class.java)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(secondary.displayId)
        startActivity(intent, options.toBundle())
    }

    private fun launchPadHere() {
        startActivity(Intent(this, PadActivity::class.java))
    }
}
