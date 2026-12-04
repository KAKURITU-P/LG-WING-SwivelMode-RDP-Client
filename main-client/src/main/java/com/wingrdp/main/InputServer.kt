package com.wingrdp.main

import android.content.Context
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Line-delimited JSON input channel on 127.0.0.1:3390 for custom input
 * clients. These clients are always untrusted: they can drive the RDP session
 * but never inject into Android.
 *
 * The official WingPad uses [PadInputService] instead, because cross-app
 * abstract LocalSockets are blocked by SELinux MCS on modern Android.
 */
class InputServer(
    private val port: Int = PORT,
    private val listener: Listener,
    private val configProvider: () -> String,
) {
    interface Listener {
        fun onListening()
        fun onClientConnected(trusted: Boolean)
        fun onClientDisconnected(trusted: Boolean)
        fun onEvent(json: String, trusted: Boolean)
        fun onError(message: String)
    }

    private data class Client(val writer: BufferedWriter)

    @Volatile
    private var running = false

    private var serverSocket: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Client>()

    fun start() {
        if (running) return
        running = true
        thread(name = "input-server") { acceptLoop() }
    }

    private fun acceptLoop() {
        try {
            // backlog 1: only one custom client is supported at a time.
            serverSocket = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
            listener.onListening()
            while (running) {
                val socket = serverSocket!!.accept()
                if (!socket.inetAddress.isLoopbackAddress) {
                    socket.close()
                    continue
                }
                thread(name = "input-client") {
                    android.util.Log.i(TAG, "tcp input client connected (untrusted, RDP only)")
                    serve(socket)
                }
            }
        } catch (e: Exception) {
            if (running) listener.onError(e.message ?: "server error")
        }
    }

    /** Sends one JSON line to every connected client; no-op when nobody is connected. */
    fun send(json: String) {
        clients.forEach { client ->
            synchronized(client.writer) {
                try {
                    client.writer.write(json)
                    client.writer.newLine()
                    client.writer.flush()
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "config send failed: ${e.message}")
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.use { s ->
                val writer = BufferedWriter(
                    OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
                )
                val reader = BufferedReader(
                    InputStreamReader(s.getInputStream(), Charsets.UTF_8)
                )
                val client = Client(writer)
                clients.add(client)
                listener.onClientConnected(false)
                // Push the current settings right after the client connects.
                synchronized(writer) {
                    try {
                        writer.write(configProvider())
                        writer.newLine()
                        writer.flush()
                    } catch (e: Exception) {
                        android.util.Log.w(TAG, "config send failed: ${e.message}")
                    }
                }
                try {
                    while (running) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) listener.onEvent(line.trim(), false)
                    }
                } finally {
                    clients.remove(client)
                    listener.onClientDisconnected(false)
                }
            }
        } catch (e: Exception) {
            if (running) {
                android.util.Log.e(
                    TAG,
                    "input client error: ${e.javaClass.simpleName}: ${e.message}",
                )
            }
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        clients.clear()
    }

    companion object {
        const val PORT = 3390
        private const val TAG = "WingRDP"
    }
}
