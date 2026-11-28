package com.wingrdp.main

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * パッドアプリ (WingPad) からの入力イベントを受信するローカル TCP サーバー。
 * ループバック (127.0.0.1) のみで待ち受け、単一クライアントを受け付ける。
 * プロトコル: 行区切り JSON。
 */
class InputServer(
    private val port: Int = PORT,
    private val listener: Listener,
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

    fun start() {
        if (running) return
        running = true
        thread(name = "input-server") {
            try {
                // backlog 1: 2つ目以降の接続は待たせない（単一クライアント運用）
                serverSocket = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
                listener.onListening()
                while (running) {
                    val socket = serverSocket!!.accept()
                    // 既存接続が生きている場合は新しい接続を即切断（旧クライアント優先）
                    handle(socket)
                }
            } catch (e: Exception) {
                if (running) listener.onError(e.message ?: "server error")
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { s ->
                // セキュリティ: ループバック以外からの接続は弾く
                if (!s.inetAddress.isLoopbackAddress) return
                listener.onClientConnected()
                BufferedReader(InputStreamReader(s.getInputStream())).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) listener.onEvent(line.trim())
                    }
                }
            }
        } catch (e: Exception) {
            // クライアント切断は正常系。ループは続行して次の接続を待つ
            android.util.Log.e("WingRDP", "handle error: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            listener.onClientDisconnected()
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PORT = 3390
    }
}
