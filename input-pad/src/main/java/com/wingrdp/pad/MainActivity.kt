package com.wingrdp.pad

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

/**
 * ランチャー Activity（メイン画面に表示）。
 * セカンド画面 (LG Wing の下液晶) を検出し、PadActivity をその画面に起動する。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var infoView: TextView

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 誤爆対策: メイン画面で起動された場合、セカンド画面に自分を再起動して
        // メイン画面側のインスタンスは即座に閉じる
        if (display?.displayId == Display.DEFAULT_DISPLAY && secondaryDisplay() != null) {
            val opts = ActivityOptions.makeBasic()
                .setLaunchDisplayId(secondaryDisplay()!!.displayId)
            // NEW_TASK で独立タスクとして再起動（呼び出し元タスクを連れて行かない）
            val restart = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(restart, opts.toBundle())
            finish()
            return
        }

        buildUi()
        refreshDisplayInfo()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#20242B"))
            setPadding(64, 64, 64, 64)
        }

        val title = TextView(this).apply {
            text = getString(R.string.launcher_title)
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        infoView = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#C9D4DC"))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 32)
        }

        val launchButton = Button(this).apply {
            text = getString(R.string.launch_pad)
            setOnClickListener { launchPad() }
        }

        val hint = TextView(this).apply {
            text = getString(R.string.launcher_hint)
            textSize = 12f
            setTextColor(Color.parseColor("#7B8894"))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }

        root.addView(title)
        root.addView(infoView)
        root.addView(launchButton)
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
        if (secondary == null) {
            sb.appendLine()
            sb.appendLine(getString(R.string.display_missing))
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
}
