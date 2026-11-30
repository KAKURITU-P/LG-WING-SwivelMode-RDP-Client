package com.wingrdp.pad

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Client for the Display input server. UI-thread calls only enqueue events;
 * all socket I/O runs on worker threads. Server-initiated `config` events are
 * delivered through [onConfig].
 */
class PadClient(
    initialDisplayTouchEnabled: Boolean = true,
    private val onState: (ConnectionState) -> Unit,
    private val onConfig: (String) -> Unit = {},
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
        outQueue.offer("") // wake the writer loop
        closeQuietly()
    }

    /** Non-blocking call from the UI thread. Events are dropped while disconnected. */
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
                val writer = BufferedWriter(
                    OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
                )
                val reader = BufferedReader(
                    InputStreamReader(s.getInputStream(), Charsets.UTF_8)
                )
                writer.write(EventJson.hello(displayTouchEnabled))
                writer.newLine()
                writer.flush()
                connected = true
                onState(ConnectionState.CONNECTED)

                // Display pushes settings (language / keyboard layout) on this socket.
                thread(name = "pad-client-reader") {
                    try {
                        while (!stopped) {
                            val line = reader.readLine() ?: break
                            if (line.isNotBlank()) onConfig(line.trim())
                        }
                    } catch (e: Exception) {
                        if (!stopped) {
                            android.util.Log.e(
                                TAG,
                                "read error: ${e.javaClass.simpleName}: ${e.message}",
                            )
                        }
                    }
                }

                while (!stopped) {
                    val line = outQueue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                    if (line.isEmpty()) continue
                    writer.write(line)
                    writer.newLine()
                    writer.flush()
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
