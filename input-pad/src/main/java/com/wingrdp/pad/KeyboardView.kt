package com.wingrdp.pad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * 自前描画の JIS キーボード。
 * - 修飾キー (Ctrl/Shift/Alt/Win) は sticky トグル: タップで固定、通常キー押下で解除
 *   （Shift/Alt/Win は通常キー押下で自動解除。Ctrl は複合操作のため維持）
 * - Fn トグルでファンクション/編集キー レイヤーに切替
 * - 押しっぱなしでキーリピート
 * - 指を滑らせて隣キーへ移動可能
 */
class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onKey(scancode: Int, mods: Mods, ext: Boolean)
        fun onUnicode(codePoint: Int)
        /** 修飾キーのトグル解除（2 回押し）時に単発発砲するための通知 */
        fun onModTap(scancode: Int, ext: Boolean)
    }

    var listener: Listener? = null

    /** status 行の Fn ボタンからレイヤーを切り替える */
    fun toggleFnMode() {
        cancelRepeat()
        fnMode = !fnMode
        symbolMode = false
        pressedRow = -1
        pressedCol = -1
        invalidate()
    }

    fun isFnMode(): Boolean = fnMode

    private val mods = Mods()
    private var fnMode = false
    private var symbolMode = false

    private val handler = Handler(Looper.getMainLooper())
    private var pressedRow = -1
    private var pressedCol = -1
    private var repeatRunnable: Runnable? = null
    private var symRunnable: Runnable? = null
    private var symFired = false

    // ---- 描画 ----
    private val bgPaint = Paint().apply { color = Color.parseColor("#20242B") }
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2E3440") }
    private val keyPressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4C566A") }
    private val modifierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3B4252") }
    private val modifierOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5E81AC") }
    private val capsOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#39AFC7") }
    private val enterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#39AFC7") }
    private val fnOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B48EAD") }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#434C5E")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ECEFF4")
        textSize = 32f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val rect = RectF()
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5E6B78")
        textSize = LABEL_HINT_SIZE
        textAlign = Paint.Align.LEFT
    }

    /** "jis" / "us" override the device locale; "" follows the device setting. */
    var keyboardLayout: String = ""
        set(value) {
            field = value
            invalidate()
        }

    private val isJapaneseLayout: Boolean
        get() = when (keyboardLayout) {
            "jis" -> true
            "us" -> false
            else -> context.resources.configuration.locales[0].language == "ja"
        }
    private val rows get() = KeyLayout.rows(fnMode, symbolMode, isJapaneseLayout)
    private var capsLockOn = false

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val rowCount = rows.size
        val rowH = height.toFloat() / rowCount
        val w = width.toFloat()

        for (r in 0 until rowCount) {
            val defs = rows[r]
            val totalWeight = defs.sumOf { it.weight.toDouble() }.toFloat()
            var x = 0f
            val top = r * rowH
            for (c in defs.indices) {
                val key = defs[c]
                val kw = key.weight / totalWeight * w
                if (key.scancode < 0 && key.unicodeCodePoint == null) {
                    x += kw
                    continue
                }
                val isPressed = r == pressedRow && c == pressedCol
                rect.set(x + 1, top + 1, x + kw - 1, top + rowH - 1)

                val paint = when {
                    (key.isFnToggle && fnMode) || (key.isSymbolToggle && symbolMode) -> fnOnPaint
                    key.isModifier && modifierOn(key) -> modifierOnPaint
                    isPressed -> keyPressedPaint
                    key.scancode == CAPS_LOCK_SCANCODE && capsLockOn -> capsOnPaint
                    key.scancode == ENTER_SCANCODE -> enterPaint
                    key.isModifier -> modifierPaint
                    else -> keyPaint
                }
                canvas.drawRoundRect(rect, 6f, 6f, paint)
                canvas.drawRoundRect(rect, 6f, 6f, strokePaint)

                val cx = x + kw / 2
                val cy = top + rowH / 2 - (labelPaint.descent() + labelPaint.ascent()) / 2
                // 通常レイヤー時: 長押し記号を薄く左上表示（副ラベル、IME のスタイル）
                if (!fnMode) {
                    val sym = key.symLabel
                    if (sym != null) {
                        hintPaint.textSize = LABEL_HINT_SIZE
                        val ht = hintPaint.measureText(sym)
                        val hmaxW = kw - 12f
                        if (hmaxW > 0 && ht > hmaxW)
                            hintPaint.textSize = LABEL_HINT_SIZE * hmaxW / ht
                        canvas.drawText(sym, x + 8f, top + rowH * 0.3f, hintPaint)
                    }
                }
                // ラベルがキー幅を超える場合のみ縮小（下限あり、サイズの統一感を保つ）
                // 0x29 は JIS では半角/全角、US ではバッククォートなので上書きしない
                val keyLabel = key.label
                labelPaint.textSize = LABEL_BASE_SIZE
                val tw = labelPaint.measureText(keyLabel)
                val maxW = kw - 10f
                if (maxW > 0 && tw > maxW) {
                    val shrunk = LABEL_BASE_SIZE * maxW / tw
                    labelPaint.textSize = if (shrunk < LABEL_MIN_SIZE) LABEL_MIN_SIZE else shrunk
                }
                canvas.drawText(keyLabel, cx, cy, labelPaint)
                x += kw
            }
        }
    }

    private fun modifierOn(key: KeyDef): Boolean = when (key.scancode) {
        0x1D -> mods.ctrl
        0x2A -> mods.shift
        0x38 -> mods.alt
        0x5B -> mods.win
        else -> false
    }

    private fun keyAt(x: Float, y: Float): Pair<Int, Int> {
        val rowH = height.toFloat() / rows.size
        val r = (y / rowH).toInt().coerceIn(0, rows.size - 1)
        val defs = rows[r]
        val totalWeight = defs.sumOf { it.weight.toDouble() }.toFloat()
        var acc = 0f
        for (i in defs.indices) {
            acc += defs[i].weight / totalWeight * width
            if (x <= acc) return r to i
        }
        return r to defs.lastIndex
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = if (event.actionMasked == MotionEvent.ACTION_DOWN) 0 else event.actionIndex
                setPressed(keyAt(event.getX(idx), event.getY(idx)))
                cancelRepeat()
                cancelSym()
                symFired = false
                val key = currentKey() ?: return true
                if (key.scancode >= 0 && key.scancode != CAPS_LOCK_SCANCODE &&
                    !key.isModifier && !key.isFnToggle && !key.isSymbolToggle) {
                    if (key.symLabel != null) scheduleSym() else scheduleRepeat()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val p = keyAt(event.x, event.y)
                if (p.first != pressedRow || p.second != pressedCol) {
                    setPressed(p)
                    cancelRepeat()
                    cancelSym()
                    symFired = false
                    val key = currentKey()
                    if (key != null && key.scancode >= 0 && key.scancode != CAPS_LOCK_SCANCODE &&
                        !key.isModifier && !key.isFnToggle && !key.isSymbolToggle) {
                        if (key.symLabel != null) scheduleSym() else scheduleRepeat()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val key = currentKey()
                cancelRepeat()
                cancelSym()
                pressedRow = -1
                pressedCol = -1
                if (event.actionMasked == MotionEvent.ACTION_UP && key != null && !symFired) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onKeyReleased(key)
                }
                symFired = false
                invalidate()
            }
        }
        return true
    }

    private fun setPressed(p: Pair<Int, Int>) {
        pressedRow = p.first
        pressedCol = p.second
        invalidate()
    }

    private fun currentKey(): KeyDef? {
        if (pressedRow < 0) return null
        return rows[pressedRow].getOrNull(pressedCol)
    }

    private fun onKeyReleased(key: KeyDef) {
        when {
            key.isFnToggle -> {
                fnMode = !fnMode
                symbolMode = false
            }
            key.isSymbolToggle -> {
                symbolMode = !symbolMode
                fnMode = false
            }
            key.isModifier -> {
                val wasOn = modifierOn(key)
                when (key.scancode) {
                    0x1D -> mods.ctrl = !mods.ctrl
                    0x2A -> mods.shift = !mods.shift
                    0x38 -> mods.alt = !mods.alt
                    0x5B -> mods.win = !mods.win
                }
                // 2 回押し（ON → OFF）で修飾キーを単発発砲（Win 2 回 = Win 単発）
                if (wasOn)
                    listener?.onModTap(key.scancode, key.scancode in KeyLayout.EXT_KEYS)
            }
            key.unicodeCodePoint != null -> {
                listener?.onUnicode(key.unicodeCodePoint)
                mods.shift = false
                mods.alt = false
                mods.win = false
            }
            key.scancode >= 0 -> {
                val ext = key.scancode in KeyLayout.EXT_KEYS
                val sendMods = Mods(
                    ctrl = mods.ctrl,
                    shift = mods.shift || key.tapShift,
                    alt = mods.alt,
                    win = mods.win,
                )
                listener?.onKey(key.scancode, sendMods, ext)
                if (key.scancode == CAPS_LOCK_SCANCODE) capsLockOn = !capsLockOn
                // スマホ IME 風: 通常キーを打った後は Shift/Alt/Win を自動解除
                // Win+D / Alt+Tab 等は一回きりの操作なので、押しっぱなしにすると
                // 次のキーにも修飾キーが付いてしまう。Ctrl は Ctrl+C 等の
                // 連続操作を可能にするため維持する。
                mods.shift = false
                mods.alt = false
                mods.win = false
            }
        }
        invalidate()
    }

    // ---- キーリピート ----

    private fun scheduleRepeat() {
        val key = currentKey() ?: return
        val sc = key.scancode
        val r = object : Runnable {
            override fun run() {
                val cur = currentKey()
                if (cur != null && cur.scancode == sc && pressedRow >= 0) {
                    listener?.onKey(sc, mods, sc in KeyLayout.EXT_KEYS)
                    handler.postDelayed(this, REPEAT_INTERVAL)
                }
            }
        }
        handler.postDelayed(r, REPEAT_DELAY)
        repeatRunnable = r
    }

    private fun cancelRepeat() {
        repeatRunnable?.let { handler.removeCallbacks(it) }
        repeatRunnable = null
    }

    // ---- 長押しで記号入力（副ラベルの記号）----

    private fun scheduleSym() {
        val key = currentKey() ?: return
        val symSc = key.symSc
        val symShift = key.symShift
        val ext = symSc in KeyLayout.EXT_KEYS
        val baseSc = key.scancode
        val r = Runnable {
            val cur = currentKey()
            if (cur != null && cur.scancode == baseSc && pressedRow >= 0) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                symFired = true
                listener?.onKey(symSc, Mods(shift = symShift), ext)
                // 長押し記号も通常キー入力と同じく Shift/Alt/Win を自動解除する
                mods.shift = false
                mods.alt = false
                mods.win = false
                invalidate()
            }
        }
        handler.postDelayed(r, SYM_LONG_PRESS)
        symRunnable = r
    }

    private fun cancelSym() {
        symRunnable?.let { handler.removeCallbacks(it) }
        symRunnable = null
    }

    override fun onDetachedFromWindow() {
        cancelRepeat()
        cancelSym()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val REPEAT_DELAY = 400L
        private const val REPEAT_INTERVAL = 50L
        private const val SYM_LONG_PRESS = 300L
        private const val CAPS_LOCK_SCANCODE = 0x3A
        private const val ENTER_SCANCODE = 0x1C
        private const val LABEL_BASE_SIZE = 30f
        private const val LABEL_MIN_SIZE = 24f
        private const val LABEL_HINT_SIZE = 16f
    }
}
