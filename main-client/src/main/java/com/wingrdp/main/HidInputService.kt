package com.wingrdp.main;

import android.util.Log

/**
 * Shizuku UserService として shell 権限で動き、/dev/uhid に仮想の物理マウスと
 * キーボードを作る。Android からは本物の USB デバイスに見えるため、
 * システム自身がポインターを描き、ソフトキーボードも出ない。
 *
 * このクラスは UserService プロセスで動くため、通常のアプリとしての Context は
 * 使えない。Display アプリとのやり取りは IHidInput 経由のみ。
 * R8 で名前を変えられては Shizuku から見つけられないためリネーム対象から外すこと。
 */
@androidx.annotation.Keep
class HidInputService : IHidInput.Stub() {

    private var keyboard: UhidDevice? = null
    private var mouse: UhidDevice? = null

    // キーボードの状態（boot protocol の 6 キーロールオーバー）
    private val pressedKeys = LinkedHashSet<Int>()
    private var mods = 0

    /**
     * デバイスを作り、OS 側ドライバが結びつくか（UHID_START が来るか）まで確認する。
     * 端末のカーネルによって受け付けやすいバス種別が違うため、候補を順に試す。
     */
    override fun status(): Int {
        synchronized(this) {
            if (keyboard != null && mouse != null) return 1
            closeDevices()
        }
        for (bus in BUS_CANDIDATES) {
            var kb: UhidDevice? = null
            var ms: UhidDevice? = null
            try {
                kb = UhidDevice("WingPad Keyboard", KEYBOARD_DESCRIPTOR, bus)
                ms = UhidDevice("WingPad Mouse", MOUSE_DESCRIPTOR, bus)
                val kbStarted = kb.awaitStart(START_TIMEOUT_MS)
                val msStarted = ms.awaitStart(500)
                Log.i(TAG, "uhid bus=0x%02x keyboard started=%b mouse started=%b".format(bus, kbStarted, msStarted))
                if (kbStarted && msStarted) {
                    synchronized(this) {
                        keyboard = kb
                        mouse = ms
                    }
                    return 1
                }
            } catch (e: Exception) {
                Log.e(TAG, "uhid device creation failed (bus=0x%02x): %s: %s".format(bus, e.javaClass.simpleName, e.message))
            }
            kb?.let { runCatching { it.close() } }
            ms?.let { runCatching { it.close() } }
        }
        return -1
    }

    override fun key(usage: Int, down: Boolean, mods: Int) {
        val device = keyboard ?: return
        val reports = synchronized(this) {
            val modifierBit = if (usage in 0xE0..0xE7) 1 shl (usage - 0xE0) else 0
            if (modifierBit != 0) {
                this.mods = if (down) this.mods or modifierBit else this.mods and modifierBit.inv()
            } else if (down) {
                this.mods = this.mods or mods
                pressedKeys.remove(usage)
                if (pressedKeys.size >= MAX_KEYS) pressedKeys.clear()
                pressedKeys.add(usage)
            } else {
                pressedKeys.remove(usage)
            }
            val list = arrayListOf(keyboardReport())
            if (!down && modifierBit == 0 && mods != 0) {
                // キーを離した後は、このキーと一緒に押された修飾キーも離す
                this.mods = this.mods and mods.inv()
                list.add(keyboardReport())
            }
            list
        }
        reports.forEach { device.writeReport(it) }
    }

    override fun mouse(dx: Int, dy: Int, buttons: Int, wheel: Int, pan: Int) {
        val device = mouse ?: return
        val x = dx.coerceIn(-2047, 2047).and(0xFFF)
        val y = dy.coerceIn(-2047, 2047).and(0xFFF)
        val packed = x.or(y.shl(12))
        device.writeReport(
            byteArrayOf(
                buttons.toByte(),
                (packed and 0xFF).toByte(),
                ((packed shr 8) and 0xFF).toByte(),
                ((packed shr 16) and 0xFF).toByte(),
                wheel.coerceIn(-127, 127).toByte(),
                pan.coerceIn(-127, 127).toByte(),
            ),
        )
    }

    override fun releaseAll() {
        val kb = keyboard
        val ms = mouse
        val empty = synchronized(this) {
            pressedKeys.clear()
            mods = 0
            keyboardReport()
        }
        kb?.writeReport(empty)
        ms?.writeReport(byteArrayOf(0, 0, 0, 0, 0, 0))
    }

    override fun destroy() {
        runCatching { releaseAll() }
        synchronized(this) { closeDevices() }
        Log.i(TAG, "HidInputService destroyed")
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun closeDevices() {
        keyboard?.let { runCatching { it.close() } }
        mouse?.let { runCatching { it.close() } }
        keyboard = null
        mouse = null
        pressedKeys.clear()
        mods = 0
    }

    private fun keyboardReport(): ByteArray {
        val report = ByteArray(KEYBOARD_REPORT_SIZE)
        report[0] = mods.toByte()
        pressedKeys.take(MAX_KEYS).forEachIndexed { i, usage -> report[2 + i] = usage.toByte() }
        return report
    }

    companion object {
        private const val TAG = "WingRDP"
        private const val MAX_KEYS = 6
        private const val KEYBOARD_REPORT_SIZE = 8
        private const val START_TIMEOUT_MS = 1500L

        /** USB / Bluetooth / 仮想 の順に試す */
        private val BUS_CANDIDATES = intArrayOf(0x03, 0x05, 0x06)

        /** HID ディスクリプタを Int 表記で書くためのヘルパー */
        private fun hid(vararg values: Int): ByteArray =
            ByteArray(values.size) { values[it].toByte() }

        /** boot protocol キーボード（修飾 8bit + LED 出力 + 6 キー） */
        private val KEYBOARD_DESCRIPTOR = hid(
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x06, // Usage (Keyboard)
            0xA1, 0x01, // Collection (Application)
            0x05, 0x07, //   Usage Page (Keyboard)
            0x19, 0xE0, //   Usage Minimum (Left Control)
            0x29, 0xE7, //   Usage Maximum (Right GUI)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x01, //   Logical Maximum (1)
            0x75, 0x01, //   Report Size (1)
            0x95, 0x08, //   Report Count (8)
            0x81, 0x02, //   Input (Data, Variable, Absolute) - modifiers
            0x95, 0x01, //   Report Count (1)
            0x75, 0x08, //   Report Size (8)
            0x81, 0x01, //   Input (Constant) - reserved
            0x05, 0x08, //   Usage Page (LEDs)
            0x19, 0x01, //   Usage Minimum (Num Lock)
            0x29, 0x03, //   Usage Maximum (Caps Lock)
            0x75, 0x01, //   Report Size (1)
            0x95, 0x03, //   Report Count (3)
            0x91, 0x02, //   Output (Data, Variable, Absolute)
            0x95, 0x05, //   Report Count (5)
            0x91, 0x01, //   Output (Constant)
            0x05, 0x07, //   Usage Page (Keyboard)
            0x19, 0x00, //   Usage Minimum (0)
            0x29, 0xFF, //   Usage Maximum (255)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0xFF, //   Logical Maximum (255)
            0x75, 0x08, //   Report Size (8)
            0x95, 0x06, //   Report Count (6)
            0x81, 0x00, //   Input (Data, Array, Absolute) - keys
            0xC0, // End Collection
        )

        /** 相対マウス（5 ボタン / X,Y 12bit / ホイール / 水平スクロール）。scrcpy 準拠 */
        private val MOUSE_DESCRIPTOR = hid(
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x02, // Usage (Mouse)
            0xA1, 0x01, // Collection (Application)
            0x09, 0x01, //   Usage (Pointer)
            0xA1, 0x00, //   Collection (Physical)
            0x05, 0x09, //     Usage Page (Buttons)
            0x19, 0x01, //     Usage Minimum (Button 1)
            0x29, 0x05, //     Usage Maximum (Button 5)
            0x15, 0x00, //     Logical Minimum (0)
            0x25, 0x01, //     Logical Maximum (1)
            0x75, 0x01, //     Report Size (1)
            0x95, 0x05, //     Report Count (5)
            0x81, 0x02, //     Input (Data, Variable, Absolute)
            0x95, 0x03, //     Report Count (3)
            0x81, 0x01, //     Input (Constant)
            0x05, 0x01, //     Usage Page (Generic Desktop)
            0x09, 0x30, //     Usage (X)
            0x09, 0x31, //     Usage (Y)
            0x16, 0x01, 0xF8, //     Logical Minimum (-2047)
            0x26, 0xFF, 0x07, //     Logical Maximum (2047)
            0x75, 0x0C, //     Report Size (12)
            0x95, 0x02, //     Report Count (2)
            0x81, 0x06, //     Input (Data, Variable, Relative)
            0x09, 0x38, //     Usage (Wheel)
            0x15, 0x81, //     Logical Minimum (-127)
            0x25, 0x7F, //     Logical Maximum (127)
            0x75, 0x08, //     Report Size (8)
            0x95, 0x01, //     Report Count (1)
            0x81, 0x06, //     Input (Data, Variable, Relative)
            0x05, 0x0C, //     Usage Page (Consumer)
            0x0A, 0x38, 0x02, //     Usage (AC Pan)
            0x95, 0x01, //     Report Count (1)
            0x81, 0x06, //     Input (Data, Variable, Relative)
            0xC0, //   End Collection
            0xC0, // End Collection
        )
    }
}
