package com.wingrdp.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.min

/**
 * RDP セッション上にマウスカーソルを描画するオーバーレイ。
 * SurfaceView の上に重ね、リモートカーソル画像を同じ比率で表示する。
 */
class CursorOverlayView(context: Context) : View(context), FreerdpSession.CursorListener {

    private var cursor: Bitmap? = null
    private var hotX = 0
    private var hotY = 0
    private var posX = 0f
    private var posY = 0f
    private var visible = false
    private var suppressed = false
    private var remoteW = 0
    private var remoteH = 0

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onDraw(canvas: Canvas) {
        if (!visible)
            return
        val bmp = cursor ?: return
        // Use one scale factor so the cursor shape is never stretched.
        val sx = if (remoteW > 0) width.toFloat() / remoteW else 1f
        val sy = if (remoteH > 0) height.toFloat() / remoteH else 1f
        val scale = min(sx, sy)
        val offsetX = if (remoteW > 0) (width - remoteW * scale) / 2f else 0f
        val offsetY = if (remoteH > 0) (height - remoteH * scale) / 2f else 0f
        canvas.drawBitmap(
            bmp,
            offsetX + posX * scale - hotX * scale,
            offsetY + posY * scale - hotY * scale,
            paint,
        )
    }

    /** Sets the remote desktop size used to scale cursor positions onto the view. */
    fun setRemoteSize(w: Int, h: Int) {
        post {
            remoteW = w
            remoteH = h
            invalidate()
        }
    }

    fun setCursor(bitmap: Bitmap, hx: Int, hy: Int) {
        post {
            cursor = bitmap
            hotX = hx
            hotY = hy
            visible = !suppressed
            invalidate()
        }
    }

    /**
     * Android 操作モード中はリモートカーソルを出さない。
     * 出しっぱなしにすると、端末側のポインターと矢印が 2 つ見えるため。
     */
    fun setSuppressed(value: Boolean) {
        post {
            suppressed = value
            if (suppressed) visible = false
            invalidate()
        }
    }

    fun setPos(x: Float, y: Float) {
        post {
            if (cursor == null) {
                cursor = defaultArrow()
                hotX = 0
                hotY = 0
            }
            posX = x
            posY = y
            visible = !suppressed
            invalidate()
        }
    }

    fun hide() {
        post {
            visible = false
            invalidate()
        }
    }

    // ---- FreerdpSession.CursorListener ----

    override fun onCursorBitmap(
        rgba: ByteArray,
        hotX: Int,
        hotY: Int,
        width: Int,
        height: Int,
    ) {
        val bitmap = buildCursor(rgba, width, height)
        if (bitmap == null) {
            android.util.Log.w("WingRDP", "Rejected cursor bitmap ${width}x$height (${rgba.size} bytes)")
            return
        }
        setCursor(bitmap, hotX, hotY)
    }

    override fun onCursorPos(x: Int, y: Int) = setPos(x.toFloat(), y.toFloat())

    override fun onCursorHide() = hide()

    override fun onCursorDefault() = setCursor(defaultArrow(), 0, 0)

    companion object {
        private const val MAX_CURSOR_DIMENSION = 512

        /** native 側で RGBA32 に正規化されたカーソルデータからビットマップを構築する */
        fun buildCursor(rgba: ByteArray, w: Int, h: Int): Bitmap? {
            if (w <= 0 || h <= 0 || w > MAX_CURSOR_DIMENSION || h > MAX_CURSOR_DIMENSION)
                return null
            val pixelCount = w * h
            if (rgba.size < pixelCount * 4) return null
            val px = IntArray(pixelCount)
            for (i in 0 until pixelCount) {
                val off = i * 4
                val r = rgba[off].toInt() and 0xFF
                val g = rgba[off + 1].toInt() and 0xFF
                val b = rgba[off + 2].toInt() and 0xFF
                val a = rgba[off + 3].toInt() and 0xFF
                px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(px, 0, w, 0, 0, w, h)
            return bmp
        }

        /** 標準矢印カーソル（白塗り＋黒縁）を生成する */
        fun defaultArrow(): Bitmap {
            val w = 28
            val h = 36
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val path = Path().apply {
                moveTo(1f, 1f)
                lineTo(1f, 25f)
                lineTo(8f, 19f)
                lineTo(11f, 31f)
                lineTo(14f, 30f)
                lineTo(11f, 18f)
                lineTo(19f, 17f)
                close()
            }
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
            }
            canvas.drawPath(path, fill)
            canvas.drawPath(path, stroke)
            return bmp
        }
    }
}
