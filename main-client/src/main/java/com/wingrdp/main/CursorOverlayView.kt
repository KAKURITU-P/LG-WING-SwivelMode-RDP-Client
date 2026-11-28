package com.wingrdp.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * RDP セッション上にマウスカーソルを描画するオーバーレイ。
 * SurfaceView の上に重ねる（リモート解像度 = ビュー サイズの 1:1 表示前提）。
 */
class CursorOverlayView(context: Context) : View(context), FreerdpSession.CursorListener {

    private var cursor: Bitmap? = null
    private var hotX = 0
    private var hotY = 0
    private var posX = 0f
    private var posY = 0f
    private var visible = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onDraw(canvas: Canvas) {
        if (!visible)
            return
        val bmp = cursor ?: return
        canvas.drawBitmap(bmp, posX - hotX, posY - hotY, paint)
    }

    fun setCursor(bitmap: Bitmap, hx: Int, hy: Int) {
        cursor = bitmap
        hotX = hx
        hotY = hy
        visible = true
        postInvalidate()
    }

    fun setPos(x: Float, y: Float) {
        posX = x
        posY = y
        visible = true
        postInvalidate()
    }

    fun hide() {
        visible = false
        postInvalidate()
    }

    // ---- FreerdpSession.CursorListener ----

    override fun onCursorBitmap(
        xor: ByteArray,
        and: ByteArray,
        hotX: Int,
        hotY: Int,
        width: Int,
        height: Int,
        mono: Boolean,
    ) {
        val bmp = buildCursor(xor, and, width, height, mono)
        if (bmp != null)
            setCursor(bmp, hotX, hotY)
    }

    override fun onCursorPos(x: Int, y: Int) = setPos(x.toFloat(), y.toFloat())

    override fun onCursorHide() = hide()

    override fun onCursorDefault() = setCursor(defaultArrow(), 0, 0)

    companion object {
        /** xor/and mask からカーソルビットマップを構築する */
        fun buildCursor(
            xor: ByteArray,
            and: ByteArray,
            w: Int,
            h: Int,
            mono: Boolean,
        ): Bitmap? {
            if (w <= 0 || h <= 0 || w > 256 || h > 256)
                return null
            val px = IntArray(w * h)

            fun bit(data: ByteArray, index: Int): Boolean =
                if (index / 8 < data.size)
                    ((data[index / 8].toInt() ushr (7 - (index % 8))) and 0x01) == 1
                else
                    false

            if (mono) {
                // RDP モノクロカーソルの標準ルール:
                //   and=1 xor=1 → 透明 / and=1 xor=0 → 反転(簡略: 白)
                //   and=0 xor=0 → 黒 /  and=0 xor=1 → 白
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val i = y * w + x
                        val a = bit(and, i)
                        val x1 = bit(xor, i)
                        px[i] = when {
                            a && x1 -> 0x00000000
                            a -> 0xFFFFFFFF.toInt()
                            x1 -> 0xFFFFFFFF.toInt()
                            else -> 0xFF000000.toInt()
                        }
                    }
                }
            } else {
                // 色付き: xor は BGRA/BGRX、and 1bpp（1 で不透明）
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val i = y * w + x
                        val off = i * 4
                        if (off + 3 >= xor.size)
                            break
                        val andBit = if (and.isNotEmpty()) bit(and, i) else true
                        val b = xor[off].toInt() and 0xFF
                        val g = xor[off + 1].toInt() and 0xFF
                        val r = xor[off + 2].toInt() and 0xFF
                        val alpha = if (andBit) 255 else 0
                        px[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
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
