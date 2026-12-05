package com.wingrdp.main

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/**
 * Experimental Android-side input injection through Shizuku.
 *
 * Only called by MainActivity after the user explicitly armed Android input.
 *
 * 2 経路を持つ。
 * - HID (優先): Shizuku UserService が /dev/uhid に本物のマウス／キーボードを作る。
 *   OS がポインターを描き、クリック・スクロール・物理キーボードとして扱われる
 *   （ソフトキーボードが出ない）。
 * - injectInputEvent (フォールバック): HID デバイスが作れない環境向けの従来経路。
 *   Shizuku runs the binder call as shell, so INJECT_EVENTS is available without
 * root. IInputManager is a non-SDK interface, hence the reflection plus
 * HiddenApiBypass.
 */
class AndroidInputInjector(private val context: Context) {

    enum class State { NOT_INSTALLED, PERMISSION_NEEDED, READY, ERROR }

    var lastError: String? = null
        private set

    var onStateChanged: ((State) -> Unit)? = null

    /** Called on the injecting thread whenever the tracked pointer moves. */
    var onCursorMoved: ((Float, Float) -> Unit)? = null

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) {
            lastError = null
            runCatching { prepare() }.onFailure { lastError = it.message }
        }
        onStateChanged?.invoke(state())
    }

    private var controller: Any? = null
    private var injectMethod: Method? = null
    private var setActionButtonMethod: Method? = null

    /** 接続済みの HID UserService。null ならフォールバック経路を使う */
    @Volatile
    private var hid: IHidInput? = null
    private var hidBinding = false
    private var hidUnavailable = false
    private var hidButtons = 0
    // ホイール 1 目盛りの端数を足し込む（未満分は次回へ繰り越す）
    private var hidScrollX = 0f
    private var hidScrollY = 0f

    private var screenW = 1080f
    private var screenH = 2340f
    private var cursorX = 0f
    private var cursorY = 0f
    private var pointerDownTime = 0L
    private var buttons = 0

    private val keyWithDisplay: Constructor<*>? by lazy {
        runCatching {
            KeyEvent::class.java.constructors.firstOrNull {
                it.parameterTypes.size == 11 &&
                    it.parameterTypes[10] == Int::class.javaPrimitiveType
            }
        }.getOrNull()
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        controller = null
        injectMethod = null
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        controller = null
        injectMethod = null
        hid = null
    }

    private val hidServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context, HidInputService::class.java))
            .daemon(false)
            .processNameSuffix("HidInput")
            .debuggable((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            .version(1)
    }

    private val hidConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = IHidInput.Stub.asInterface(binder)
            // 仮想デバイスの生成は 1～2 秒待つ。ここはメインスレッドなので、
            // そのまま待つと Display ごと固まり、Input の操作も止まる。別スレッドで行う。
            Thread({
                val ok = runCatching { service.status() == 1 }
                    .onFailure { lastError = it.message ?: "HID device creation failed" }
                    .getOrDefault(false)
                if (ok) hid = service else hidUnavailable = true
                hidBinding = false
                onStateChanged?.invoke(state())
            }, "wingrdp-hid-status").start()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            hid = null
            hidBinding = false
        }

        override fun onBindingDied(name: ComponentName?) {
            hid = null
            hidBinding = false
            hidUnavailable = false
        }
    }

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(permissionListener) }
        runCatching { Shizuku.addBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.addBinderDeadListener(binderDeadListener) }
    }

    fun destroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching {
            if (hidBinding) Shizuku.unbindUserService(hidServiceArgs, hidConnection, true)
        }
        hid = null
    }

    /**
     * 画面上の矢印が必要か。HID 経路では OS 自身がポインターを描くので不要。
     * HID の準備中（まだ未接続）の間も出さない。すると接続後にポインターが二重に見えるため。
     */
    fun usesOverlayCursor(): Boolean = hid == null && hidUnavailable

    fun state(): State {
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) {
            lastError = e.message ?: "Shizuku is not available"
            return State.NOT_INSTALLED
        }
        if (!granted) {
            lastError = null
            return State.PERMISSION_NEEDED
        }
        if (controller == null) {
            val result = runCatching { prepare() }
            if (result.isFailure) {
                lastError = result.exceptionOrNull()?.message ?: "prepare failed"
                return State.ERROR
            }
        }
        lastError = null
        return State.READY
    }

    fun requestPermission() {
        try {
            Shizuku.requestPermission(0)
        } catch (e: Throwable) {
            lastError = e.message ?: "permission request failed"
            onStateChanged?.invoke(state())
        }
    }

    private fun prepare() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            HiddenApiBypass.addHiddenApiExemptions("L")
        }
        val binder: IBinder = SystemServiceHelper.getSystemService("input")
            ?: error("input service binder is unavailable")
        val wrapped = ShizukuBinderWrapper(binder)
        val stubClass = Class.forName("android.hardware.input.IInputManager\$Stub")
        val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
        controller = asInterface.invoke(null, wrapped)
            ?: error("IInputManager is unavailable")
        val managerClass = Class.forName("android.hardware.input.IInputManager")
        injectMethod = managerClass.getDeclaredMethod(
            "injectInputEvent",
            InputEvent::class.java,
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        // Hidden API. Required for ACTION_BUTTON_PRESS/RELEASE, which mouse-aware
        // apps (Chrome, WebView, ...) use instead of ACTION_DOWN/UP.
        // HID デバイスの生成は時間がかかるので非同期で行う。
        // 繋がるまでの間はフォールバック経路が使われる。
        val shizukuAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!hidBinding && hid == null && !hidUnavailable && shizukuAlive) {
            hidBinding = true
            runCatching { Shizuku.bindUserService(hidServiceArgs, hidConnection) }
                .onFailure { hidBinding = false }
        }
        setActionButtonMethod = runCatching {
            MotionEvent::class.java.getDeclaredMethod(
                "setActionButton",
                Int::class.javaPrimitiveType,
            )
        }.getOrNull()?.apply { isAccessible = true }
        resetCursor()
    }

    fun resetCursor() {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display: Display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
            ?: displayManager.displays.firstOrNull()
            ?: return
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        screenW = metrics.widthPixels.toFloat().coerceAtLeast(1f)
        screenH = metrics.heightPixels.toFloat().coerceAtLeast(1f)
        cursorX = screenW / 2f
        cursorY = screenH / 2f
        pointerDownTime = 0L
        buttons = 0
        notifyCursor()
    }

    fun cursorPositionX(): Float = cursorX

    fun cursorPositionY(): Float = cursorY

    private fun notifyCursor() {
        runCatching { onCursorMoved?.invoke(cursorX, cursorY) }
    }

    private fun inject(event: InputEvent) {
        if (controller == null) prepare()
        val target = controller ?: error("input injection is not ready")
        val method = injectMethod ?: error("input injection is not ready")
        val ok = method.invoke(target, event, 0) as? Boolean ?: false
        if (!ok) {
            android.util.Log.w(
                TAG,
                "injectInputEvent rejected ${event.javaClass.simpleName}",
            )
        }
    }

    private fun motionEvent(
        action: Int,
        x: Float,
        y: Float,
        buttonState: Int,
        metaState: Int = 0,
        vScroll: Float = 0f,
        hScroll: Float = 0f,
        actionButton: Int = 0,
    ): MotionEvent {
        val now = SystemClock.uptimeMillis()
        val downTime = if (pointerDownTime > 0L) pointerDownTime else now
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 1f
            size = 1f
            if (vScroll != 0f) setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
            if (hScroll != 0f) setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
        }
        val event = MotionEvent.obtain(
            downTime, now, action, 1,
            arrayOf(properties), arrayOf(coords),
            metaState, buttonState, 1f, 1f,
            0, 0, InputDevice.SOURCE_MOUSE, Display.DEFAULT_DISPLAY,
        )
        if (actionButton != 0) {
            runCatching { setActionButtonMethod?.invoke(event, actionButton) }
                .onFailure { android.util.Log.w(TAG, "setActionButton failed", it) }
        }
        return event
    }

    private fun keyEvent(keyCode: Int, scancode: Int, down: Boolean, metaState: Int): KeyEvent {
        val now = SystemClock.uptimeMillis()
        val action = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        return (keyWithDisplay?.newInstance(
            now, now, action, keyCode, 0, metaState,
            0, scancode, 0, InputDevice.SOURCE_KEYBOARD, Display.DEFAULT_DISPLAY,
        ) as? KeyEvent) ?: KeyEvent(now, now, action, keyCode, 0, metaState)
    }

    /** HID の修飾ビット (LCtrl, LShift, LAlt, LGUI) */
    private fun hidMods(ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean): Int {
        var bits = 0
        if (ctrl) bits = bits or 0x01
        if (shift) bits = bits or 0x02
        if (alt) bits = bits or 0x04
        if (win) bits = bits or 0x08
        return bits
    }

    /**
     * パッドが JIS 配列か。Android 側の解釈は US 配列なので、JIS のキーパッドのみ文字を経由する。Display の詳細設定に従う（「端末に従う」の場合は日本語ロケールなら JIS）。
     */
    private fun padLayoutIsJis(): Boolean {
        val setting = AppSettings.keyboardLayout(context)
        if (setting == AppSettings.LAYOUT_US) return false
        if (setting == AppSettings.LAYOUT_JIS) return true
        return context.resources.configuration.locales[0]?.language == "ja"
    }

    /**
     * Windows JIS 配列で、スキャンコード（× Shift）が生む文字。
     * 数字・英字・対応外は null。数字はここを通さず位置のまま渡す。
     */
    private fun jisKeyToChar(sc: Int, shift: Boolean): Char? {
        val pair = JIS_KEYS[sc] ?: return null
        return if (shift) pair.second else pair.first
    }

    /** Android keycode → HID Usage ID (Keyboard / Keypad page 0x07) */
    private fun keycodeToUsage(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_A -> 0x04
        in KeyEvent.KEYCODE_B..KeyEvent.KEYCODE_Z -> code - KeyEvent.KEYCODE_A + 0x04
        KeyEvent.KEYCODE_0 -> 0x27
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_1 + 0x1E
        KeyEvent.KEYCODE_ENTER -> 0x28
        KeyEvent.KEYCODE_ESCAPE -> 0x29
        KeyEvent.KEYCODE_DEL -> 0x2A
        KeyEvent.KEYCODE_TAB -> 0x2B
        KeyEvent.KEYCODE_SPACE -> 0x2C
        KeyEvent.KEYCODE_MINUS -> 0x2D
        KeyEvent.KEYCODE_EQUALS -> 0x2E
        KeyEvent.KEYCODE_LEFT_BRACKET -> 0x2F
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 0x30
        KeyEvent.KEYCODE_BACKSLASH -> 0x31
        KeyEvent.KEYCODE_SEMICOLON -> 0x33
        KeyEvent.KEYCODE_APOSTROPHE -> 0x34
        KeyEvent.KEYCODE_GRAVE -> 0x35
        KeyEvent.KEYCODE_COMMA -> 0x36
        KeyEvent.KEYCODE_PERIOD -> 0x37
        KeyEvent.KEYCODE_SLASH -> 0x38
        KeyEvent.KEYCODE_CAPS_LOCK -> 0x39
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> code - KeyEvent.KEYCODE_F1 + 0x3A
        KeyEvent.KEYCODE_INSERT -> 0x49
        KeyEvent.KEYCODE_MOVE_HOME -> 0x4A
        KeyEvent.KEYCODE_PAGE_UP -> 0x4B
        KeyEvent.KEYCODE_FORWARD_DEL -> 0x4C
        KeyEvent.KEYCODE_MOVE_END -> 0x4D
        KeyEvent.KEYCODE_PAGE_DOWN -> 0x4E
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0x4F
        KeyEvent.KEYCODE_DPAD_LEFT -> 0x50
        KeyEvent.KEYCODE_DPAD_DOWN -> 0x51
        KeyEvent.KEYCODE_DPAD_UP -> 0x52
        KeyEvent.KEYCODE_MENU -> 0x65
        KeyEvent.KEYCODE_CTRL_LEFT -> 0xE0
        KeyEvent.KEYCODE_SHIFT_LEFT -> 0xE1
        KeyEvent.KEYCODE_ALT_LEFT -> 0xE2
        KeyEvent.KEYCODE_META_LEFT -> 0xE3
        KeyEvent.KEYCODE_META_RIGHT -> 0xE7
        else -> 0
    }

    private fun modsMeta(ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean): Int {
        var meta = 0
        if (ctrl) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (shift) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (alt) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (win) meta = meta or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        return meta
    }

    private fun injectKey(code: Int, scancode: Int, down: Boolean, meta: Int) {
        inject(keyEvent(code, scancode, down, meta))
    }

    fun onKey(
        sc: Int, down: Boolean, ext: Boolean,
        ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean,
    ) {
        if (state() != State.READY) return
        val code = scancodeToKeyCode(sc, ext)
        if (code == KeyEvent.KEYCODE_UNKNOWN) {
            lastError = String.format("unsupported scancode 0x%02X", sc)
            return
        }
        val target = hid
        if (target != null) {
            // 記号キーは、パッドの配列で印字された文字になるように送る。
            // スキャンコードを位置のまま渡すと、Android 側の配列で別の文字になるため
            var usage = keycodeToUsage(code)
            var needShift = shift
            // JIS の半角/全角キー。US 配列の ` として解釈されないよう、専用の HID Usage で送る。
            // カーネルはこれを KEY_ZENKAKUHANKAKU(85) に変え、Android は KEYCODE_ZENKAKU_HANKAKU にする
            if (padLayoutIsJis() && sc == 0x29) {
                usage = HID_USAGE_ZENKAKU_HANKAKU
                needShift = false
            }
            // 円記号は US 配列に無いのでバックスラッシュとして出す
            val symbol = if (padLayoutIsJis()) {
                jisKeyToChar(sc, shift)?.let { if (it == '￥') '\\' else it }
            } else {
                null
            }
            if (symbol != null) {
                // Android 側はこの仮想キーボードを US 配列として解釈する（実機確認）。
                // そのため、印字された文字 → US 配列のキーに変える
                charToKey(symbol)?.let {
                    usage = keycodeToUsage(it.first)
                    needShift = it.second
                }
            }
            if (usage != 0) target.key(usage, down, hidMods(ctrl, needShift, alt, win))
            return
        }
        injectKey(code, sc, down, modsMeta(ctrl, shift, alt, win))
    }

    /**
     * 印字された文字が分かっているキー。Android 側はこの仮想キーボードを US 配列として解釈するので、
     * 文字 → US 配列のキーで送ればパッドの配列に依らず正しい文字になる。
     */
    /** @return 仮想キーボードで打てた場合 true。false なら呼び出し側が別の手段で送る */
    fun onPrintedKey(cp: Int, down: Boolean, ctrl: Boolean, alt: Boolean, win: Boolean): Boolean {
        if (state() != State.READY || hid == null) return false
        // 円記号は US 配列にキーが無い。JIS の ¥ キー (KEY_YEN → KEYCODE_YEN) として送る
        if (cp == 0xFFE5 || cp == 0xA5) {
            hid?.key(HID_USAGE_YEN, down, hidMods(ctrl, false, alt, win))
            return true
        }
        val c = Character.toChars(cp).first()
        val mapped = charToKey(c) ?: return false
        val usage = keycodeToUsage(mapped.first)
        if (usage == 0) return false
        hid?.key(usage, down, hidMods(ctrl, mapped.second, alt, win))
        return true
    }

    fun onTapMod(sc: Int, ext: Boolean) {
        if (state() != State.READY) return
        val code = scancodeToKeyCode(sc, ext)
        if (code == KeyEvent.KEYCODE_UNKNOWN) return
        val target = hid
        if (target != null) {
            val usage = keycodeToUsage(code)
            if (usage != 0) {
                target.key(usage, true, 0)
                target.key(usage, false, 0)
            }
            return
        }
        injectKey(code, sc, true, 0)
        injectKey(code, sc, false, 0)
    }

    fun onUnicode(codePoint: Int) {
        if (state() != State.READY) return
        val char = try {
            String(Character.toChars(codePoint)).first()
        } catch (_: Exception) {
            return
        }
        if (hid != null) {
            // Android 側はこの仮想キーボードを US 配列として解釈する（実機確認）。
            // そのため、文字 → US 配列のキーに変えて送る。表に無い文字は出せないため何もしない
            val viaLayout = charToKey(char)?.let { keycodeToUsage(it.first) to it.second }
            if (viaLayout != null && viaLayout.first != 0) {
                val mods = if (viaLayout.second) 0x02 else 0
                hid?.key(viaLayout.first, true, mods)
                hid?.key(viaLayout.first, false, mods)
                return
            }
            // キーが無い文字（￥ など）は下の直接入力に落ちる
        }
        val mapped = charToKey(char)
        if (mapped != null) {
            val meta = if (mapped.second) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
            injectKey(mapped.first, 0, true, meta)
            injectKey(mapped.first, 0, false, meta)
            return
        }
        // キーに対応しない文字は ACTION_MULTIPLE（adb shell input text と同じ仕組み）で直接届ける。
        // DOWN/UP に文字を付けた KEYCODE_UNKNOWN は、アプリによっては無視される。
        // KeyEvent(long, String) は non-SDK API なのでリフレクションで使う。
        val result = runCatching {
            val chars = String(Character.toChars(codePoint))
            val ctor = KeyEvent::class.java.getDeclaredConstructor(
                java.lang.Long.TYPE, String::class.java,
            ).apply { isAccessible = true }
            val event = ctor.newInstance(SystemClock.uptimeMillis(), chars) as KeyEvent
            inject(event)
        }
        if (result.isFailure) {
            lastError = "unicode U+%04X is not supported".format(codePoint)
            Log.w(TAG, "unicode input U+%04X failed: ${result.exceptionOrNull()}")
        }
    }

    fun onMouse(dx: Int, dy: Int) {
        if (state() != State.READY) return
        val target = hid
        if (target != null) {
            target.mouse(dx * SENSITIVITY, dy * SENSITIVITY, hidButtons, 0, 0)
            return
        }
        cursorX = (cursorX + dx * SENSITIVITY).coerceIn(0f, screenW - 1f)
        cursorY = (cursorY + dy * SENSITIVITY).coerceIn(0f, screenH - 1f)
        val action = if (buttons != 0) MotionEvent.ACTION_MOVE else MotionEvent.ACTION_HOVER_MOVE
        inject(motionEvent(action, cursorX, cursorY, buttons))
        notifyCursor()
    }

    fun onButton(btn: String, down: Boolean) {
        if (state() != State.READY) return
        val bit = if (btn == "right") MotionEvent.BUTTON_SECONDARY else MotionEvent.BUTTON_PRIMARY
        val target = hid
        if (target != null) {
            val hidBit = if (btn == "right") 0x02 else 0x01
            hidButtons = if (down) hidButtons or hidBit else hidButtons and hidBit.inv()
            target.mouse(0, 0, hidButtons, 0, 0)
            return
        }
        if (down) {
            val firstButton = buttons == 0
            if (firstButton) pointerDownTime = SystemClock.uptimeMillis()
            buttons = buttons or bit
            // Mouse-aware apps expect ACTION_DOWN only for the first button and
            // ACTION_BUTTON_PRESS for every press (Chrome/WebView ignore DOWN/UP
            // alone, see scrcpy's Controller#injectTouch).
            if (firstButton) {
                inject(motionEvent(MotionEvent.ACTION_DOWN, cursorX, cursorY, buttons))
            }
            inject(
                motionEvent(
                    MotionEvent.ACTION_BUTTON_PRESS, cursorX, cursorY, buttons,
                    actionButton = bit,
                ),
            )
        } else {
            buttons = buttons and bit.inv()
            inject(
                motionEvent(
                    MotionEvent.ACTION_BUTTON_RELEASE, cursorX, cursorY, buttons,
                    actionButton = bit,
                ),
            )
            if (buttons == 0) {
                inject(motionEvent(MotionEvent.ACTION_UP, cursorX, cursorY, 0))
                pointerDownTime = 0L
            }
        }
    }

    fun onTap(btn: String) {
        onButton(btn, true)
        onButton(btn, false)
    }

    fun onScroll(dx: Int, dy: Int) {
        if (state() != State.READY) return
        val target = hid
        if (target != null) {
            // 指を上に動かした分（dy 負）で画面を上へスクロールさせる（HID ホイールは正が「上」）。
            // RDP のホイールとは符号の流れが違うので、Android 操作では逆向きにする。1 目盛りは大きいので割って減らす
            hidScrollY += dy.toFloat() / HID_SCROLL_DIVISOR
            hidScrollX += dx.toFloat() / HID_SCROLL_DIVISOR
            val wheel = hidScrollY.toInt()
            val pan = hidScrollX.toInt()
            hidScrollY -= wheel
            hidScrollX -= pan
            if (wheel != 0 || pan != 0) target.mouse(0, 0, hidButtons, wheel, pan)
            return
        }
        inject(motionEvent(
            MotionEvent.ACTION_SCROLL, cursorX, cursorY, buttons,
            vScroll = -dy.toFloat(), hScroll = dx.toFloat(),
        ))
    }

    /** Android 操作モードを OFF にするときに押しっぱなしを残さない */
    fun releaseAll() {
        hid?.releaseAll()
        hidButtons = 0
        hidScrollX = 0f
        hidScrollY = 0f
        buttons = 0
        pointerDownTime = 0L
    }

    private fun scancodeToKeyCode(sc: Int, ext: Boolean): Int = when (sc) {
        0x01 -> KeyEvent.KEYCODE_ESCAPE
        0x02 -> KeyEvent.KEYCODE_1
        0x03 -> KeyEvent.KEYCODE_2
        0x04 -> KeyEvent.KEYCODE_3
        0x05 -> KeyEvent.KEYCODE_4
        0x06 -> KeyEvent.KEYCODE_5
        0x07 -> KeyEvent.KEYCODE_6
        0x08 -> KeyEvent.KEYCODE_7
        0x09 -> KeyEvent.KEYCODE_8
        0x0A -> KeyEvent.KEYCODE_9
        0x0B -> KeyEvent.KEYCODE_0
        0x0C, 0x73 -> KeyEvent.KEYCODE_MINUS
        0x0D -> KeyEvent.KEYCODE_EQUALS
        0x0E -> KeyEvent.KEYCODE_DEL
        0x0F -> KeyEvent.KEYCODE_TAB
        0x10 -> KeyEvent.KEYCODE_Q
        0x11 -> KeyEvent.KEYCODE_W
        0x12 -> KeyEvent.KEYCODE_E
        0x13 -> KeyEvent.KEYCODE_R
        0x14 -> KeyEvent.KEYCODE_T
        0x15 -> KeyEvent.KEYCODE_Y
        0x16 -> KeyEvent.KEYCODE_U
        0x17 -> KeyEvent.KEYCODE_I
        0x18 -> KeyEvent.KEYCODE_O
        0x19 -> KeyEvent.KEYCODE_P
        0x1A -> KeyEvent.KEYCODE_LEFT_BRACKET
        0x1B -> KeyEvent.KEYCODE_RIGHT_BRACKET
        0x1C -> KeyEvent.KEYCODE_ENTER
        0x1D -> KeyEvent.KEYCODE_CTRL_LEFT
        0x1E -> KeyEvent.KEYCODE_A
        0x1F -> KeyEvent.KEYCODE_S
        0x20 -> KeyEvent.KEYCODE_D
        0x21 -> KeyEvent.KEYCODE_F
        0x22 -> KeyEvent.KEYCODE_G
        0x23 -> KeyEvent.KEYCODE_H
        0x24 -> KeyEvent.KEYCODE_J
        0x25 -> KeyEvent.KEYCODE_K
        0x26 -> KeyEvent.KEYCODE_L
        0x27 -> KeyEvent.KEYCODE_SEMICOLON
        0x28 -> KeyEvent.KEYCODE_APOSTROPHE
        0x29 -> KeyEvent.KEYCODE_GRAVE
        0x2A -> KeyEvent.KEYCODE_SHIFT_LEFT
        0x2B, 0x7D -> KeyEvent.KEYCODE_BACKSLASH
        0x2C -> KeyEvent.KEYCODE_Z
        0x2D -> KeyEvent.KEYCODE_X
        0x2E -> KeyEvent.KEYCODE_C
        0x2F -> KeyEvent.KEYCODE_V
        0x30 -> KeyEvent.KEYCODE_B
        0x31 -> KeyEvent.KEYCODE_N
        0x32 -> KeyEvent.KEYCODE_M
        0x33 -> KeyEvent.KEYCODE_COMMA
        0x34 -> KeyEvent.KEYCODE_PERIOD
        0x35 -> KeyEvent.KEYCODE_SLASH
        0x38 -> KeyEvent.KEYCODE_ALT_LEFT
        0x39 -> KeyEvent.KEYCODE_SPACE
        0x3A -> KeyEvent.KEYCODE_CAPS_LOCK
        0x3B -> KeyEvent.KEYCODE_F1
        0x3C -> KeyEvent.KEYCODE_F2
        0x3D -> KeyEvent.KEYCODE_F3
        0x3E -> KeyEvent.KEYCODE_F4
        0x3F -> KeyEvent.KEYCODE_F5
        0x40 -> KeyEvent.KEYCODE_F6
        0x41 -> KeyEvent.KEYCODE_F7
        0x42 -> KeyEvent.KEYCODE_F8
        0x43 -> KeyEvent.KEYCODE_F9
        0x44 -> KeyEvent.KEYCODE_F10
        0x47 -> KeyEvent.KEYCODE_MOVE_HOME
        0x48 -> KeyEvent.KEYCODE_DPAD_UP
        0x49 -> KeyEvent.KEYCODE_PAGE_UP
        0x4B -> KeyEvent.KEYCODE_DPAD_LEFT
        0x4D -> KeyEvent.KEYCODE_DPAD_RIGHT
        0x4F -> KeyEvent.KEYCODE_MOVE_END
        0x50 -> KeyEvent.KEYCODE_DPAD_DOWN
        0x51 -> KeyEvent.KEYCODE_PAGE_DOWN
        0x52 -> KeyEvent.KEYCODE_INSERT
        0x53 -> KeyEvent.KEYCODE_FORWARD_DEL
        0x57 -> KeyEvent.KEYCODE_F11
        0x58 -> KeyEvent.KEYCODE_F12
        0x5B -> if (ext) KeyEvent.KEYCODE_META_RIGHT else KeyEvent.KEYCODE_META_LEFT
        0x5C -> KeyEvent.KEYCODE_META_RIGHT
        0x5D -> KeyEvent.KEYCODE_MENU
        else -> KeyEvent.KEYCODE_UNKNOWN
    }

    /** Pair of Android keycode and whether Shift is needed. */
    private fun charToKey(char: Char): Pair<Int, Boolean>? = when (char) {
        ' ' -> KeyEvent.KEYCODE_SPACE to false
        '!' -> KeyEvent.KEYCODE_1 to true
        '"' -> KeyEvent.KEYCODE_APOSTROPHE to true
        '#' -> KeyEvent.KEYCODE_3 to true
        '$' -> KeyEvent.KEYCODE_4 to true
        '%' -> KeyEvent.KEYCODE_5 to true
        '&' -> KeyEvent.KEYCODE_7 to true
        '\'' -> KeyEvent.KEYCODE_APOSTROPHE to false
        '(' -> KeyEvent.KEYCODE_9 to true
        ')' -> KeyEvent.KEYCODE_0 to true
        '*' -> KeyEvent.KEYCODE_8 to true
        '+' -> KeyEvent.KEYCODE_EQUALS to true
        ',' -> KeyEvent.KEYCODE_COMMA to false
        '-' -> KeyEvent.KEYCODE_MINUS to false
        '.' -> KeyEvent.KEYCODE_PERIOD to false
        '/' -> KeyEvent.KEYCODE_SLASH to false
        ':' -> KeyEvent.KEYCODE_SEMICOLON to true
        ';' -> KeyEvent.KEYCODE_SEMICOLON to false
        '<' -> KeyEvent.KEYCODE_COMMA to true
        '=' -> KeyEvent.KEYCODE_EQUALS to false
        '>' -> KeyEvent.KEYCODE_PERIOD to true
        '?' -> KeyEvent.KEYCODE_SLASH to true
        '@' -> KeyEvent.KEYCODE_2 to true
        '[' -> KeyEvent.KEYCODE_LEFT_BRACKET to false
        '\\' -> KeyEvent.KEYCODE_BACKSLASH to false
        ']' -> KeyEvent.KEYCODE_RIGHT_BRACKET to false
        '^' -> KeyEvent.KEYCODE_6 to true
        '_' -> KeyEvent.KEYCODE_MINUS to true
        '`' -> KeyEvent.KEYCODE_GRAVE to false
        '{' -> KeyEvent.KEYCODE_LEFT_BRACKET to true
        '|' -> KeyEvent.KEYCODE_BACKSLASH to true
        '}' -> KeyEvent.KEYCODE_RIGHT_BRACKET to true
        '~' -> KeyEvent.KEYCODE_GRAVE to true
        else -> when (char) {
            in 'a'..'z' -> char.uppercaseChar().code - 'A'.code + KeyEvent.KEYCODE_A to false
            in 'A'..'Z' -> char.code - 'A'.code + KeyEvent.KEYCODE_A to true
            in '0'..'9' -> char.code - '0'.code + KeyEvent.KEYCODE_0 to false
            else -> null
        }
    }

    companion object {
        /** Windows JIS 配列: 記号キーのスキャンコード → (無 Shift, Shift)。Shift 側が無ければ null */
        private val JIS_KEYS: Map<Int, Pair<Char?, Char?>> = mapOf(
            0x0C to ('-' to '='), 0x0D to ('^' to '~'),
            0x1A to ('@' to '`'), 0x1B to ('[' to '{'), 0x2B to (']' to '}'),
            0x27 to (';' to '+'), 0x28 to (':' to '*'),
            0x33 to (',' to '<'), 0x34 to ('.' to '>'), 0x35 to ('/' to '?'),
            0x73 to ('\\' to '_'), 0x7D to ('\uFFE5' to '|'),
        )

        /** HID Usage (Keyboard page) の日本語キー。カーネルの hid_keyboard[] 表と整合する値 */
        private const val HID_USAGE_ZENKAKU_HANKAKU = 0x8D
        private const val HID_USAGE_YEN = 0x85

        private const val SENSITIVITY = 2
        /**
         * パッドのスクロール量 この値で HID ホイール 1 目盛り。
         * パッドの量は「指の移動ピクセル × 1.5」なので、指約 80px で 1 目盛り。
         * Android は 1 目盛りで大きくスクロールするため、物理マウスと同じ目盛り数に合わせる。
         */
        private const val HID_SCROLL_DIVISOR = 120f
        private const val TAG = "WingRDP"
    }
}
