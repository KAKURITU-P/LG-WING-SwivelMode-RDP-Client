package com.wingrdp.pad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.hypot
import kotlin.math.min

/** Trackpad with a dedicated left-click strip, one-finger scroll strip, and two-finger gestures. */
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

    private enum class Gesture {
        IDLE,
        MOVE,
        EDGE_SCROLL,
        TWO_FINGER_SCROLL,
        LEFT_CLICK_DRAG,
    }

    var listener: Listener? = null
    var sensitivity = 1.8f
    var scrollFactor = 1.5f

    private val handler = Handler(Looper.getMainLooper())
    private var gesture = Gesture.IDLE
    private var activePointerId = NO_POINTER
    private var clickPointerId = NO_POINTER
    private var scrollPointerA = NO_POINTER
    private var scrollPointerB = NO_POINTER
    private var leftButtonDown = false
    private var longPressStarted = false
    private var clickPointerDragActive = false
    private var suppressTap = false

    private var lastX = 0f
    private var lastY = 0f
    private var lastA_X = 0f
    private var lastA_Y = 0f
    private var lastB_X = 0f
    private var lastB_Y = 0f
    private var clickAnchorX = 0f
    private var clickAnchorY = 0f
    private var downTime = 0L
    private var totalDist = 0f
    private var scrollRemainderX = 0f
    private var scrollRemainderY = 0f
    private val leftClickDeadZonePx = LEFT_CLICK_DEAD_ZONE_DP * resources.displayMetrics.density

    private val longPressRunnable = Runnable {
        if (gesture == Gesture.MOVE && activePointerId != NO_POINTER &&
            !leftButtonDown && totalDist < TAP_MAX_DIST
        ) {
            longPressStarted = true
            beginLeftButton(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private val bgPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.touch_bg)
    }
    private val leftClickPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.touch_click_zone)
    }
    private val scrollAreaPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.touch_scroll)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_lane)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_lane_alt)
        strokeWidth = 3f
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.key_pressed)
        textAlign = Paint.Align.CENTER
    }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_handle)
        textAlign = Paint.Align.CENTER
    }
    private val scrollPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_handle)
        textAlign = Paint.Align.CENTER
    }
    private val leftClickLabel = resources.getString(R.string.trackpad_left_click)
    private val moveLabel = resources.getString(R.string.trackpad_move)
    private val rightClickHint = resources.getString(R.string.trackpad_right_click_hint)
    private val scrollLabel = resources.getString(R.string.trackpad_scroll)

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val clickWidth = width * LEFT_CLICK_STRIP_RATIO
        val scrollLeft = width * (1f - SCROLL_STRIP_RATIO)
        canvas.drawRect(0f, 0f, clickWidth, height.toFloat(), leftClickPaint)
        canvas.drawRect(scrollLeft, 0f, width.toFloat(), height.toFloat(), scrollAreaPaint)
        canvas.drawLine(clickWidth, 0f, clickWidth, height.toFloat(), dividerPaint)
        canvas.drawLine(scrollLeft, 0f, scrollLeft, height.toFloat(), dividerPaint)

        val moveCenterX = (clickWidth + scrollLeft) / 2f
        val centerY = height / 2f
        val moveAreaWidth = (scrollLeft - clickWidth).coerceAtLeast(0f)
        val radius = min(moveAreaWidth * 0.30f, height * 0.30f)
        if (radius > 0f) canvas.drawCircle(moveCenterX, centerY, radius, ringPaint)

        guidePaint.textSize = min(26f, clickWidth * 0.15f)
        canvas.drawText(leftClickLabel, clickWidth / 2f, centeredBaseline(centerY, guidePaint), guidePaint)

        guidePaint.textSize = 26f
        canvas.drawText(moveLabel, moveCenterX, centeredBaseline(centerY - 13f, guidePaint), guidePaint)
        detailPaint.textSize = 17f
        canvas.drawText(rightClickHint, moveCenterX,
            centeredBaseline(centerY + 18f, detailPaint), detailPaint)

        scrollPaint.textSize = min(22f, (width - scrollLeft) * 0.17f)
        canvas.drawText(scrollLabel, (scrollLeft + width) / 2f,
            centeredBaseline(centerY, scrollPaint), scrollPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleDown(event)
            MotionEvent.ACTION_POINTER_DOWN -> handlePointerDown(event)
            MotionEvent.ACTION_MOVE -> handleMove(event)
            MotionEvent.ACTION_POINTER_UP -> handlePointerUp(event)
            MotionEvent.ACTION_UP -> finishGesture(event, cancelled = false)
            MotionEvent.ACTION_CANCEL -> finishGesture(event, cancelled = true)
        }
        return true
    }

    private fun handleDown(event: MotionEvent) {
        handler.removeCallbacks(longPressRunnable)
        releaseLeftButton()
        resetGestureState()

        val id = event.getPointerId(event.actionIndex)
        val x = event.getX(event.actionIndex)
        val y = event.getY(event.actionIndex)
        activePointerId = id
        downTime = event.eventTime
        lastX = x
        lastY = y

        when {
            isLeftClickZone(x) -> {
                gesture = Gesture.LEFT_CLICK_DRAG
                clickPointerId = id
                clickAnchorX = x
                clickAnchorY = y
                beginLeftButton(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            isScrollZone(x) -> gesture = Gesture.EDGE_SCROLL
            else -> {
                gesture = Gesture.MOVE
                handler.postDelayed(longPressRunnable, LONG_PRESS_TIME)
            }
        }
    }

    private fun handlePointerDown(event: MotionEvent) {
        val newId = event.getPointerId(event.actionIndex)
        when (gesture) {
            Gesture.LEFT_CLICK_DRAG -> {
                // Keep the click finger held; use the other pointer to move the cursor.
                if (activePointerId == clickPointerId && newId != clickPointerId) {
                    activePointerId = newId
                    lastX = event.getX(event.actionIndex)
                    lastY = event.getY(event.actionIndex)
                }
            }
            Gesture.MOVE, Gesture.EDGE_SCROLL -> {
                handler.removeCallbacks(longPressRunnable)
                if (leftButtonDown) releaseLeftButton()
                longPressStarted = false
                val firstId = activePointerId
                val firstIndex = event.findPointerIndex(firstId)
                if (firstIndex < 0) return

                gesture = Gesture.TWO_FINGER_SCROLL
                scrollPointerA = firstId
                scrollPointerB = newId
                lastA_X = event.getX(firstIndex)
                lastA_Y = event.getY(firstIndex)
                lastB_X = event.getX(event.actionIndex)
                lastB_Y = event.getY(event.actionIndex)
                scrollRemainderX = 0f
                scrollRemainderY = 0f
                totalDist = 0f
                downTime = event.eventTime
                activePointerId = NO_POINTER
            }
            Gesture.TWO_FINGER_SCROLL, Gesture.IDLE -> Unit
        }
    }

    private fun handleMove(event: MotionEvent) {
        when (gesture) {
            Gesture.MOVE -> moveActivePointer(event, allowLongPress = true)
            Gesture.EDGE_SCROLL -> scrollActivePointer(event)
            Gesture.LEFT_CLICK_DRAG -> moveDuringLeftClick(event)
            Gesture.TWO_FINGER_SCROLL -> scrollWithTwoPointers(event)
            Gesture.IDLE -> Unit
        }
    }

    private fun moveActivePointer(event: MotionEvent, allowLongPress: Boolean) {
        val index = event.findPointerIndex(activePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)
        val dx = x - lastX
        val dy = y - lastY
        totalDist += hypot(dx, dy)
        if (allowLongPress && totalDist >= TAP_MAX_DIST) {
            handler.removeCallbacks(longPressRunnable)
        }
        emitMove(dx, dy)
        lastX = x
        lastY = y
    }

    private fun moveDuringLeftClick(event: MotionEvent) {
        val index = event.findPointerIndex(activePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)

        if (activePointerId == clickPointerId) {
            val fromAnchorX = x - clickAnchorX
            val fromAnchorY = y - clickAnchorY
            val distance = hypot(fromAnchorX, fromAnchorY)
            if (distance > leftClickDeadZonePx) {
                if (clickPointerDragActive) {
                    emitMove(x - lastX, y - lastY)
                } else {
                    val beyondDeadZone = (distance - leftClickDeadZonePx) / distance
                    emitMove(fromAnchorX * beyondDeadZone, fromAnchorY * beyondDeadZone)
                    clickPointerDragActive = true
                }
            }
        } else {
            emitMove(x - lastX, y - lastY)
        }
        lastX = x
        lastY = y
    }

    private fun scrollActivePointer(event: MotionEvent) {
        val index = event.findPointerIndex(activePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)
        val scaledY = (y - lastY) * scrollFactor + scrollRemainderY
        val scrollY = scaledY.toInt()
        scrollRemainderY = scaledY - scrollY
        if (scrollY != 0) listener?.onScroll(0, scrollY)
        lastX = x
        lastY = y
    }

    private fun scrollWithTwoPointers(event: MotionEvent) {
        val indexA = event.findPointerIndex(scrollPointerA)
        val indexB = event.findPointerIndex(scrollPointerB)
        if (indexA < 0 || indexB < 0) return
        val ax = event.getX(indexA)
        val ay = event.getY(indexA)
        val bx = event.getX(indexB)
        val by = event.getY(indexB)
        val midDx = (ax + bx - lastA_X - lastB_X) / 2f
        val midDy = (ay + by - lastA_Y - lastB_Y) / 2f
        totalDist += hypot(midDx, midDy)

        val scaledX = midDx * scrollFactor + scrollRemainderX
        val scaledY = midDy * scrollFactor + scrollRemainderY
        val scrollX = scaledX.toInt()
        val scrollY = scaledY.toInt()
        scrollRemainderX = scaledX - scrollX
        scrollRemainderY = scaledY - scrollY
        if (scrollX != 0 || scrollY != 0) listener?.onScroll(scrollX, scrollY)

        lastA_X = ax
        lastA_Y = ay
        lastB_X = bx
        lastB_Y = by
    }

    private fun handlePointerUp(event: MotionEvent) {
        val liftedId = event.getPointerId(event.actionIndex)
        when (gesture) {
            Gesture.LEFT_CLICK_DRAG -> handleLeftDragPointerUp(event, liftedId)
            Gesture.TWO_FINGER_SCROLL -> handleTwoFingerPointerUp(event, liftedId)
            Gesture.MOVE, Gesture.EDGE_SCROLL -> {
                if (liftedId == activePointerId) {
                    val remainingId = remainingPointerId(event, liftedId)
                    if (remainingId == NO_POINTER) {
                        gesture = Gesture.IDLE
                        activePointerId = NO_POINTER
                    } else {
                        activePointerId = remainingId
                        setLastPosition(event, remainingId)
                        suppressTap = true
                    }
                }
            }
            Gesture.IDLE -> Unit
        }
    }

    private fun handleLeftDragPointerUp(event: MotionEvent, liftedId: Int) {
        if (liftedId == clickPointerId) {
            releaseLeftButton()
            clickPointerId = NO_POINTER
            clickPointerDragActive = false
            val remainingId = remainingPointerId(event, liftedId, activePointerId)
            if (remainingId == NO_POINTER) {
                gesture = Gesture.IDLE
                activePointerId = NO_POINTER
            } else {
                gesture = Gesture.MOVE
                activePointerId = remainingId
                setLastPosition(event, remainingId)
                downTime = event.eventTime
                totalDist = 0f
                suppressTap = true
            }
        } else if (liftedId == activePointerId) {
            val remainingId = remainingPointerId(event, liftedId, clickPointerId)
            if (remainingId == NO_POINTER) {
                releaseLeftButton()
                gesture = Gesture.IDLE
                activePointerId = NO_POINTER
                clickPointerId = NO_POINTER
            } else {
                activePointerId = remainingId
                setLastPosition(event, remainingId)
                if (remainingId == clickPointerId) {
                    clickAnchorX = lastX
                    clickAnchorY = lastY
                }
            }
        }
    }

    private fun handleTwoFingerPointerUp(event: MotionEvent, liftedId: Int) {
        if (event.pointerCount == 2) {
            if (totalDist < TAP_MAX_DIST && event.eventTime - downTime < TAP_MAX_TIME) {
                listener?.onTap("right")
            }
            val remainingId = remainingPointerId(event, liftedId)
            scrollPointerA = NO_POINTER
            scrollPointerB = NO_POINTER
            if (remainingId == NO_POINTER) {
                gesture = Gesture.IDLE
                return
            }
            activePointerId = remainingId
            setLastPosition(event, remainingId)
            gesture = if (isScrollZone(lastX)) Gesture.EDGE_SCROLL else Gesture.MOVE
            downTime = event.eventTime
            totalDist = 0f
            suppressTap = true
            return
        }

        if (liftedId == scrollPointerA || liftedId == scrollPointerB) {
            val previousId = if (liftedId == scrollPointerA) scrollPointerB else scrollPointerA
            val replacement = untrackedPointerId(event, liftedId, previousId)
            if (replacement == NO_POINTER) {
                gesture = Gesture.IDLE
                scrollPointerA = NO_POINTER
                scrollPointerB = NO_POINTER
            } else if (liftedId == scrollPointerA) {
                scrollPointerA = replacement
                setLastScrollPositions(event)
            } else {
                scrollPointerB = replacement
                setLastScrollPositions(event)
            }
        }
    }

    private fun finishGesture(event: MotionEvent, cancelled: Boolean) {
        handler.removeCallbacks(longPressRunnable)
        if (gesture == Gesture.LEFT_CLICK_DRAG || leftButtonDown) {
            releaseLeftButton()
        } else if (!cancelled && gesture == Gesture.MOVE && !suppressTap &&
            !longPressStarted && totalDist < TAP_MAX_DIST &&
            event.eventTime - downTime < TAP_MAX_TIME
        ) {
            listener?.onTap("left")
        }
        resetGestureState()
    }

    private fun beginLeftButton(feedback: Int) {
        if (leftButtonDown) return
        leftButtonDown = true
        performHapticFeedback(feedback)
        listener?.onButton("left", true)
    }

    private fun releaseLeftButton() {
        if (!leftButtonDown) return
        leftButtonDown = false
        listener?.onButton("left", false)
    }

    private fun remainingPointerId(
        event: MotionEvent,
        excludedId: Int,
        preferredId: Int = NO_POINTER,
    ): Int {
        if (preferredId != NO_POINTER && preferredId != excludedId &&
            event.findPointerIndex(preferredId) >= 0
        ) return preferredId
        for (index in 0 until event.pointerCount) {
            val id = event.getPointerId(index)
            if (id != excludedId) return id
        }
        return NO_POINTER
    }

    private fun untrackedPointerId(
        event: MotionEvent,
        excludedA: Int,
        excludedB: Int,
    ): Int {
        for (index in 0 until event.pointerCount) {
            val id = event.getPointerId(index)
            if (id != excludedA && id != excludedB) return id
        }
        return NO_POINTER
    }

    private fun setLastPosition(event: MotionEvent, pointerId: Int) {
        val index = event.findPointerIndex(pointerId)
        if (index < 0) return
        lastX = event.getX(index)
        lastY = event.getY(index)
    }

    private fun setLastScrollPositions(event: MotionEvent) {
        val indexA = event.findPointerIndex(scrollPointerA)
        val indexB = event.findPointerIndex(scrollPointerB)
        if (indexA < 0 || indexB < 0) return
        lastA_X = event.getX(indexA)
        lastA_Y = event.getY(indexA)
        lastB_X = event.getX(indexB)
        lastB_Y = event.getY(indexB)
    }

    private fun isLeftClickZone(x: Float): Boolean =
        x <= width * LEFT_CLICK_STRIP_RATIO

    private fun isScrollZone(x: Float): Boolean =
        x >= width * (1f - SCROLL_STRIP_RATIO)

    private fun centeredBaseline(centerY: Float, paint: Paint): Float =
        centerY - (paint.descent() + paint.ascent()) / 2f

    private fun emitMove(dx: Float, dy: Float) {
        listener?.onMove((dx * sensitivity).toInt(), (dy * sensitivity).toInt())
    }

    private fun resetGestureState() {
        gesture = Gesture.IDLE
        activePointerId = NO_POINTER
        clickPointerId = NO_POINTER
        scrollPointerA = NO_POINTER
        scrollPointerB = NO_POINTER
        longPressStarted = false
        clickPointerDragActive = false
        suppressTap = false
        totalDist = 0f
        scrollRemainderX = 0f
        scrollRemainderY = 0f
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        releaseLeftButton()
        resetGestureState()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val NO_POINTER = -1
        private const val LEFT_CLICK_STRIP_RATIO = 0.16f
        private const val SCROLL_STRIP_RATIO = 0.16f
        private const val LEFT_CLICK_DEAD_ZONE_DP = 10f
        private const val TAP_MAX_DIST = 24f
        private const val TAP_MAX_TIME = 250L
        private const val LONG_PRESS_TIME = 400L
    }
}
