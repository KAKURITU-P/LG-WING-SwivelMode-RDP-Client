package com.wingrdp.main

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Local TCP server that receives input events from WingRDP Input (or a custom
 * client) and pushes display-side settings back to it.
 */
class InputServer(
    private val port: Int = PORT,
    private val listener: Listener,
    private val configProvider: () -> String,
) {
    interface Listener {
        fun onListening()
        fun onClientConnected()
        fun onClientDisconnected()
        fun onEvent(json: String)
        fun onError(message: String)
    }

    @Volatile
    private var running = false

    private var serverSocket: ServerSocket? = null
    private val writeLock = Any()

    @Volatile
    private var clientWriter: BufferedWriter? = null

    fun start() {
        if (running) return
        running = true
        thread(name = "input-server") {
            try {
                // backlog 1: only one client is supported at a time.
                serverSocket = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
                listener.onListening()
                while (running) {
                    val socket = serverSocket!!.accept()
                    handle(socket)
                }
            } catch (e: Exception) {
                if (running) listener.onError(e.message ?: "server error")
            }
        }
    }

    /** Sends one JSON line to the connected client; no-op when nobody is connected. */
    fun send(json: String) {
        synchronized(writeLock) {
            try {
                clientWriter?.let { writer ->
                    writer.write(json)
                    writer.newLine()
                    writer.flush()
                }
            } catch (e: Exception) {
                android.util.Log.w("WingRDP", "config send failed: ${e.message}")
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { s ->
                // Security: reject anything that is not loopback.
                if (!s.inetAddress.isLoopbackAddress) return
                val writer = BufferedWriter(
                    OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
                )
                synchronized(writeLock) { clientWriter = writer }
                listener.onClientConnected()
                // Push the current settings right after the client says hello.
                send(configProvider())
                BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8)).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) listener.onEvent(line.trim())
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("WingRDP", "handle error: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            synchronized(writeLock) { clientWriter = null }
            listener.onClientDisconnected()
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        synchronized(writeLock) { clientWriter = null }
    }

    companion object {
        const val PORT = 3390
    }
}
