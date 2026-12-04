package com.wingrdp.main

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * Pointer arrow for the experimental Android control mode.
 *
 * Android draws the system mouse sprite only for events that reach the native
 * InputReader (physical mice, uinput). Events injected through
 * IInputManager.injectInputEvent() bypass that path, so the injector's absolute
 * cursor position is unknown to the system. This overlay mirrors the position
 * the injector is using, on the default display.
 *
 * The window is added on the default display, is not touchable and is only
 * shown while Android input is armed.
 */
class AndroidCursorOverlay(context: Context) {

    private val appContext = context.applicationContext
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var view: CursorView? = null
    private var params: WindowManager.LayoutParams? = null
    private var shown = false

    fun canDraw(): Boolean = Settings.canDrawOverlays(appContext)

    /**
     * Tries to grant SYSTEM_ALERT_WINDOW through Shizuku (shell appops), then
     * reports the result on the main thread.
     */
    fun requestPermissionAsync(onResult: (Boolean) -> Unit) {
        if (canDraw()) {
            onResult(true)
            return
        }
        Thread({
            val granted = grantWithShizuku()
            mainHandler.post { onResult(granted) }
        }, "cursor-overlay-permission").start()
    }

    private fun grantWithShizuku(): Boolean {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return false
        return runCatching {
            // Shizuku 13 keeps the process helper private, but the bundled
            // class is our own code, so reflection is not blocked.
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }
            val command = arrayOf(
                "appops", "set", appContext.packageName, "SYSTEM_ALERT_WINDOW", "allow",
            )
            val process = method.invoke(null, command, null, null) as Process
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                false
            } else {
                process.exitValue() == 0 && canDraw()
            }
        }.getOrDefault(false)
    }

    fun openPermissionSettings() {
        val intents = listOf(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${appContext.packageName}"),
            ),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { appContext.startActivity(intent) }.isSuccess
            if (ok) return
        }
    }

    /** Shows the arrow, or moves it when already visible. */
    fun show(x: Float, y: Float) {
        if (!canDraw()) return
        val existing = view
        if (shown && existing != null) {
            move(x, y)
            return
        }
        val arrow = existing ?: CursorView(appContext).also { view = it }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x.toInt()
            this.y = y.toInt()
        }
        val added = runCatching { windowManager.addView(arrow, lp) }.isSuccess
        if (added) {
            params = lp
            shown = true
        }
    }

    fun move(x: Float, y: Float) {
        val lp = params ?: return
        if (!shown) return
        val nx = x.toInt()
        val ny = y.toInt()
        if (lp.x == nx && lp.y == ny) return
        lp.x = nx
        lp.y = ny
        val arrow = view ?: return
        runCatching { windowManager.updateViewLayout(arrow, lp) }
    }

    fun hide() {
        if (!shown) return
        shown = false
        val arrow = view ?: return
        params = null
        runCatching { windowManager.removeView(arrow) }
    }

    private class CursorView(context: Context) : View(context) {

        private val density = resources.displayMetrics.density
        private val margin = 1.5f * density

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * density
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = Color.BLACK
        }
        private val path = Path()

        init {
            fun point(x: Float, y: Float) = path.lineTo(x * density, y * density)
            path.moveTo(0f, 0f)
            point(0f, 16f)
            point(3.9f, 12.4f)
            point(6.6f, 19f)
            point(9.4f, 17.8f)
            point(6.7f, 11.3f)
            point(11.3f, 11.3f)
            path.close()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(
                (11.3f * density + margin * 2f).toInt().coerceAtLeast(1),
                (19f * density + margin * 2f).toInt().coerceAtLeast(1),
            )
        }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.translate(margin, margin)
            canvas.drawPath(path, fill)
            canvas.drawPath(path, stroke)
            canvas.restore()
        }
    }
}
