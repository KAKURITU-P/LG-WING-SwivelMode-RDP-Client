package com.wingrdp.pad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * タッチパッド。
 * - 1 本指スライド: カーソル移動（相対 delta 送信）
 * - 軽タップ: 左クリック / 2 本指タップ: 右クリック
 * - 2 本指スライド: スクロール
 * - 長押し: 左ボタン押下（ドラッグ）
 */
class TouchPadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onMove(dx: Int, dy: Int)
        fun onTap(btn: String)
        fun onButton(btn: String, down: Boolean)
        fun onScroll(dx: Int, dy: Int)
    }

    var listener: Listener? = null

    /** 指の移動 → カーソル移動の係数（Phase 3 で加速カーブに置換） */
    var sensitivity = 1.8f
    var scrollFactor = 0.45f

    private val handler = Handler(Looper.getMainLooper())

    // タッチ状態
    private var pointers = 0
    private var lastX = 0f
    private var lastY = 0f
    private var last2X = 0f
    private var last2Y = 0f
    private var downTime = 0L
    private var totalDist = 0f

    private var dragging = false
    private var longPressFired = false
    private var multiTapDone = false /* 2 本指タップ判定済み: 後続 UP で左クリック誤発を防止 */

    private val longPressRunnable = Runnable {
        if (pointers == 1 && totalDist < TAP_MAX_DIST) {
            longPressFired = true
            dragging = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener?.onButton("left", true)
        }
    }

    // ---- 描画 ----
    private val bgPaint = Paint().apply { color = Color.parseColor("#1B1F26") }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#313844")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4C566A")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, width / 4f, ringPaint)
        canvas.drawText("TRACKPAD", cx, cy - (labelPaint.descent() + labelPaint.ascent()) / 2, labelPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointers = 1
                lastX = event.x
                lastY = event.y
                downTime = event.eventTime
                totalDist = 0f
                longPressFired = false
                multiTapDone = false
                handler.postDelayed(longPressRunnable, LONG_PRESS_TIME)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                pointers = 2
                // 長押しドラッグは 2 本目で中断
                handler.removeCallbacks(longPressRunnable)
                if (dragging) {
                    dragging = false
                    listener?.onButton("left", false)
                }
                lastX = event.getX(0)
                lastY = event.getY(0)
                last2X = event.getX(1)
                last2Y = event.getY(1)
                downTime = event.eventTime
                totalDist = 0f
            }

            MotionEvent.ACTION_MOVE -> {
                if (pointers == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    totalDist += hypot(dx, dy)
                    if (dragging || !longPressFired) {
                        emitMove(dx, dy)
                    }
                    lastX = event.x
                    lastY = event.y
                } else if (pointers == 2) {
                    val nx0 = event.getX(0); val ny0 = event.getY(0)
                    val nx1 = event.getX(1); val ny1 = event.getY(1)
                    val midDx = (nx0 + nx1) / 2 - (lastX + last2X) / 2
                    val midDy = (ny0 + ny1) / 2 - (lastY + last2Y) / 2
                    totalDist += hypot(midDx, midDy)
                    listener?.onScroll(
                        (midDx * scrollFactor).toInt(),
                        (midDy * scrollFactor).toInt(),
                    )
                    lastX = nx0; lastY = ny0
                    last2X = nx1; last2Y = ny1
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (pointers == 2) {
                    // 2 本指タップ判定（ほぼ動かず上げた場合）
                    if (totalDist < TAP_MAX_DIST && event.eventTime - downTime < TAP_MAX_TIME) {
                        listener?.onTap("right")
                        multiTapDone = true
                    }
                    // 残った 1 本で再開
                    pointers = 1
                    val remain = if (event.actionIndex == 0) 1 else 0
                    lastX = event.getX(remain)
                    lastY = event.getY(remain)
                    downTime = event.eventTime
                    totalDist = 0f
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (dragging) {
                    dragging = false
                    listener?.onButton("left", false)
                } else if (event.actionMasked == MotionEvent.ACTION_UP && !multiTapDone) {
                    val elapsed = event.eventTime - downTime
                    if (pointers == 1 && totalDist < TAP_MAX_DIST && elapsed < TAP_MAX_TIME) {
                        listener?.onTap("left")
                    }
                }
                pointers = 0
                longPressFired = false
                multiTapDone = false
            }
        }
        return true
    }

    private fun emitMove(dx: Float, dy: Float) {
        listener?.onMove(
            (dx * sensitivity).toInt(),
            (dy * sensitivity).toInt(),
        )
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val TAP_MAX_DIST = 24f
        private const val TAP_MAX_TIME = 250L
        private const val LONG_PRESS_TIME = 400L
    }
}
