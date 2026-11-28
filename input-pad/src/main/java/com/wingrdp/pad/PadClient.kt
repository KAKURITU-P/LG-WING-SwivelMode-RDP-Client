package com.wingrdp.pad

import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * メインアプリの入力サーバー (127.0.0.1:3390) へのクライアント。
 *
 * UI スレッドからは送信キューへの投入のみを行い、実際のネットワーク I/O は
 * すべてワーカースレッドで実行する（NetworkOnMainThreadException 回避）。
 * 切断を検知すると 2 秒待って自動再接続する。
 */
class PadClient(
    initialDisplayTouchEnabled: Boolean = true,
    private val onState: (ConnectionState) -> Unit,
) {

    enum class ConnectionState { CONNECTING, CONNECTED, RETRYING }

    private val outQueue = LinkedBlockingQueue<String>()
    private var socket: Socket? = null

    @Volatile
    private var connected = false

    @Volatile
    private var stopped = false

    @Volatile
    private var displayTouchEnabled = initialDisplayTouchEnabled

    fun start() {
        stopped = false
        thread(name = "pad-client") { connectLoop() }
    }

    fun stop() {
        stopped = true
        outQueue.offer("") // poll 中のワーカーを目覚めさせる
        closeQuietly()
    }

    /**
     * UI スレッドから呼ばれる。ノンブロッキングでキューに投入するだけ。
     * 未接続中のイベントは破棄する。
     */
    fun send(line: String) {
        if (!connected || stopped) return
        outQueue.offer(line)
    }

    fun setDisplayTouchEnabled(enabled: Boolean) {
        displayTouchEnabled = enabled
        send(EventJson.displayTouch(enabled))
    }

    private fun connectLoop() {
        while (!stopped) {
            try {
                onState(ConnectionState.CONNECTING)
                val s = Socket()
                s.connect(InetSocketAddress("127.0.0.1", PORT), 3000)
                socket = s
                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream()))
                w.write(EventJson.hello(displayTouchEnabled))
                w.newLine()
                w.flush()
                connected = true
                onState(ConnectionState.CONNECTED)
                // 送信ループ: キューから取り出してこのスレッドで書き込む
                while (!stopped) {
                    val line = outQueue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                    if (line.isEmpty()) continue
                    w.write(line)
                    w.newLine()
                    w.flush()
                }
                break // stopped
            } catch (e: Exception) {
                if (stopped) break
                android.util.Log.e(TAG, "connection ended: ${e.javaClass.simpleName}: ${e.message}")
                connected = false
                outQueue.clear()
                onState(ConnectionState.RETRYING)
                try {
                    Thread.sleep(2000)
                } catch (_: InterruptedException) {
                    break
                }
            } finally {
                connected = false
                closeQuietly()
            }
        }
    }

    private fun closeQuietly() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PORT = 3390
        private const val TAG = "WingPad"
    }
}
