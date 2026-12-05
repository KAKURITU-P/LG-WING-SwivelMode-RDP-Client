package com.wingrdp.main

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.Closeable
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * /dev/uhid 上の仮想 HID デバイス 1 つ。
 *
 * Shizuku UserService（shell 権限）プロセスからのみ開ける。構造体は
 * linux/uhid.h の packed レイアウトを手で詰める（JNI を増やさないため）。
 */
class UhidDevice(name: String, descriptor: ByteArray, private val bus: Int = BUS_USB) : Closeable {

    /** カーネルから UHID_START が来る＝OS 側のドライバが結びついた */
    private val started = java.util.concurrent.CountDownLatch(1)
    val isStarted: Boolean get() = started.count == 0L
    fun awaitStart(ms: Long): Boolean = started.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS)

    private val fd: FileDescriptor = Os.open(UHID_PATH, OsConstants.O_RDWR, 0)
    private val reader: Thread

    @Volatile
    private var closed = false

    private var lastLed = -1

    init {
        // カーネル版によって受け付ける作成要求の形式が違うため、候補を順に試す
        var lastError: ErrnoException? = null
        var created = false
        for ((label, bytes) in createCandidates(name, descriptor, bus)) {
            try {
                Os.write(fd, bytes, 0, bytes.size)
                Log.i(TAG, "uhid created ($name) with $label")
                created = true
                break
            } catch (e: ErrnoException) {
                Log.w(TAG, "uhid create ($name) $label failed: ${e.message}")
                lastError = e
            }
        }
        if (!created) {
            runCatching { Os.close(fd) }
            throw lastError ?: IllegalStateException("uhid create failed")
        }
        reader = Thread({ readLoop() }, "uhid-$name").apply {
            isDaemon = true
            start()
        }
    }

    /** UHID_INPUT2: デバイスからホスト(OS)への報告 */
    fun writeReport(report: ByteArray) {
        if (closed) return
        val buf = ByteBuffer.allocate(6 + report.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(UHID_INPUT2)
        buf.putShort(report.size.toShort())
        buf.put(report)
        writeRaw(buf.array())
    }

    private fun writeRaw(bytes: ByteArray) {
        try {
            Os.write(fd, bytes, 0, bytes.size)
        } catch (e: ErrnoException) {
            if (!closed) Log.w(TAG, "uhid write failed: ${e.message}")
        }
    }

    private fun readLoop() {
        val buffer = ByteArray(UHID_EVENT_SIZE)
        while (!closed) {
            val n = try {
                Os.read(fd, buffer, 0, buffer.size)
            } catch (e: ErrnoException) {
                break
            }
            if (n <= 4) break
            val type = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN).int
            when (type) {
                UHID_START -> started.countDown()
                UHID_GET_REPORT -> {
                    // 機能レポートは持たない。応答しないとカーネルが待つので即座にエラーを返す
                    // struct uhid_get_report_reply_req { u32 id; u16 err; u16 size; u8 data[] }
                    val reply = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                    reply.putInt(UHID_GET_REPORT_REPLY)
                    reply.putInt(ByteBuffer.wrap(buffer, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int)
                    reply.putShort(1) // err
                    reply.putShort(0)
                    writeRaw(reply.array())
                }
                UHID_OUTPUT -> {
                    // struct uhid_output_req { u8 data[4096]; u16 size; u8 rtype }
                    // キーボードなら LED 状態（bit1 Num, bit2 Caps, bit3 Scroll）。
                    // Caps が ON だと Shift+文字の大小が反転するため、原因調査のために記録する
                    if (n > 4 + HID_MAX_DESCRIPTOR_SIZE + 3) {
                        val size = ByteBuffer.wrap(buffer, 4 + HID_MAX_DESCRIPTOR_SIZE, 2)
                            .order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                        if (size > 0) {
                            val led = buffer[4].toInt() and 0xFF
                            if (led != lastLed) {
                                lastLed = led
                                Log.i(TAG, "keyboard leds: caps=${(led and 0x02) != 0} num=${(led and 0x01) != 0}")
                            }
                        }
                    }
                }
                // UHID_START / UHID_OPEN は無視してよい
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { writeRaw(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(UHID_DESTROY).array()) }
        runCatching { Os.close(fd) }
    }

    companion object {
        private const val TAG = "WingRDP"
        private const val UHID_PATH = "/dev/uhid"

        // linux/uhid.h の enum uhid_event_type
        private const val UHID_DESTROY = 1
        private const val UHID_START = 2
        private const val UHID_OUTPUT = 6
        private const val UHID_GET_REPORT = 9
        private const val UHID_GET_REPORT_REPLY = 10
        private const val UHID_CREATE2 = 11
        private const val UHID_INPUT2 = 12
        /** Android 11 未満のカーネルで使う廃止済みの作成イベント */

        private const val HID_MAX_DESCRIPTOR_SIZE = 4096
        private const val BUS_USB = 0x03

        /** struct uhid_event の最大サイズ（type + 最大の union メンバ） */
        private const val UHID_EVENT_SIZE = 4 + 4 + HID_MAX_DESCRIPTOR_SIZE + 5 * 4 + 3 * 128

        /**
         * 作成要求 (UHID_CREATE2)。linux/uhid.h の packed レイアウトを手で詰める:
         * name[128], phys[64], uniq[64], rd_size(u16), bus(u16),
         * vendor, product, version, country (u32), rd_data[rd_size]
         */
        private fun createCandidates(name: String, descriptor: ByteArray, bus: Int): List<Pair<String, ByteArray>> {
            val buf = ByteBuffer.allocate(4 + 256 + 20 + descriptor.size).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(UHID_CREATE2)
            putFixed(buf, name, 128)
            putFixed(buf, "WingPad", 64)
            putFixed(buf, "", 64)
            buf.putShort(descriptor.size.toShort()) // rd_size
            buf.putShort(bus.toShort())
            buf.putInt(0x18D1) // vendor
            buf.putInt(0x2D01) // product
            buf.putInt(0x0100) // version
            buf.putInt(0) // country
            buf.put(descriptor)
            return listOf("CREATE2" to buf.array())
        }

        private fun putFixed(buf: ByteBuffer, value: String, size: Int) {
            val bytes = value.toByteArray(Charsets.US_ASCII).copyOf(size)
            buf.put(bytes)
        }
    }
}
