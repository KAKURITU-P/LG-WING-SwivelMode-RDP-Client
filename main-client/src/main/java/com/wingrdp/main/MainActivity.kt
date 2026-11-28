package com.wingrdp.main

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.util.Date

class MainActivity : AppCompatActivity(), InputServer.Listener {

    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var server: InputServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()

        server = InputServer(listener = this)
        server.start()
    }

    override fun onDestroy() {
        server.stop()
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
        }

        val title = TextView(this).apply {
            text = "WingRDP — 入力サーバー"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(48, 40, 48, 16)
        }

        statusView = TextView(this).apply {
            text = "起動中…"
            textSize = 15f
            setTextColor(Color.parseColor("#7FE3A0"))
            setPadding(48, 0, 48, 24)
        }

        val padButton = android.widget.Button(this).apply {
            text = "WingPad をサブ画面に起動"
            textSize = 15f
            setOnClickListener { launchPadOnSecondary() }
        }

        logView = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#C9D4DC"))
            setPadding(48, 24, 48, 48)
            movementMethod = android.text.method.ScrollingMovementMethod()
        }

        val scroll = ScrollView(this).apply { addView(logView) }

        root.addView(title)
        root.addView(statusView)
        root.addView(padButton)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, 1f
        ))
        setContentView(root)
    }

    /**
     * WingPad（別アプリ）のランチャー Activity をセカンド画面に直接起動する。
     * WingPad 側は誤ってメイン画面で起動しても自己再配置するため保険が二重。
     */
    private fun launchPadOnSecondary() {
        val dm = getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        val secondary = dm.displays.firstOrNull { it.displayId != android.view.Display.DEFAULT_DISPLAY }
            ?: run {
                appendLog("セカンド画面が見つかりません（回転モードを確認）")
                return
            }
        val intent = Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            // NEW_TASK 必須: 付けないと WingRDP のタスクに積まれ、
            // タスクごとセカンド画面へ移動してメイン画面の WingRDP が消える
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setClassName("com.wingrdp.pad", "com.wingrdp.pad.MainActivity")
        }
        val opts = android.app.ActivityOptions.makeBasic()
            .setLaunchDisplayId(secondary.displayId)
        startActivity(intent, opts.toBundle())
        appendLog("WingPad を Display ${secondary.displayId} に起動")
    }

    private fun appendLog(line: String) {
        val time = DateFormat.getTimeFormat(this).format(Date())
        logView.append("[$time] $line\n")
        android.util.Log.d(TAG, line)
    }

    // ---- InputServer.Listener ----

    override fun onListening() = runOnUiThread {
        statusView.text = "TCP 127.0.0.1:${InputServer.PORT} で待機中 — WingPad を起動してください"
    }

    override fun onClientConnected() = runOnUiThread {
        appendLog("● WingPad 接続")
    }

    override fun onClientDisconnected() = runOnUiThread {
        appendLog("○ WingPad 切断")
    }

    override fun onEvent(json: String) = runOnUiThread {
        appendLog(formatEvent(json))
    }

    override fun onError(message: String) = runOnUiThread {
        statusView.text = "サーバーエラー: $message"
        statusView.setTextColor(Color.parseColor("#E37F7F"))
    }

    companion object {
        private const val TAG = "WingRDP"
    }

    private fun formatEvent(json: String): String {
        return try {
            val o = JSONObject(json)
            when (o.optString("t")) {
                "hello" -> "hello (app=${o.optString("app")} v=${o.optInt("v")})"
                "key" -> {
                    val mods = buildString {
                        if (o.optInt("c") == 1) append("Ctrl+")
                        if (o.optInt("s") == 1) append("Shift+")
                        if (o.optInt("a") == 1) append("Alt+")
                        if (o.optInt("w") == 1) append("Win+")
                    }
                    "KEY  ${mods}sc=0x%02X ${if (o.optBoolean("down")) "↓" else "↑"}"
                        .format(o.optInt("sc"))
                }
                "mouse" -> "MOUSE dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                "tap" -> "TAP ${o.optString("btn")}"
                "btn" -> "BTN ${o.optString("btn")} ${if (o.optBoolean("down")) "↓" else "↑"}"
                "scroll" -> "SCROLL dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                else -> json
            }
        } catch (_: Exception) {
            json
        }
    }
}
