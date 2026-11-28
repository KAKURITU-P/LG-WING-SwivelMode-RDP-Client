package com.wingrdp.pad

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * メインアプリの入力サーバー (127.0.0.1:3390) へのクライアント。
 * 切断を検知すると 2 秒待って自動再接続する。
 */
class PadClient(private val onState: (String) -> Unit) {

    private val lock = Any()
    private var writer: BufferedWriter? = null
    private var socket: Socket? = null

    @Volatile
    private var connected = false

    @Volatile
    private var stopped = false

    fun start() {
        stopped = false
        thread(name = "pad-client") { connectLoop() }
    }

    fun stop() {
        stopped = true
        closeQuietly()
    }

    private fun connectLoop() {
        while (!stopped) {
            try {
                onState("接続中…")
                val s = Socket()
                s.connect(InetSocketAddress("127.0.0.1", PORT), 3000)
                socket = s
                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream()))
                synchronized(lock) {
                    writer = w
                    w.write(EventJson.hello())
                    w.newLine()
                    w.flush()
                }
                connected = true
                onState("接続済み")
                // サーバー側は通常送信しないが、切断検知のためブロック読み取りを続ける
                BufferedReader(InputStreamReader(s.getInputStream())).use { reader ->
                    while (reader.readLine() != null) {
                        // keepalive 想定: 何もしない
                    }
                }
                throw IOException("connection closed")
            } catch (e: Exception) {
                if (stopped) break
                connected = false
                synchronized(lock) { writer = null }
                onState("未接続 — 2 秒後に再試行")
                try {
                    Thread.sleep(2000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    fun send(line: String) {
        if (!connected) return
        synchronized(lock) {
            try {
                writer?.write(line)
                writer?.newLine()
                writer?.flush()
            } catch (e: Exception) {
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
    }
}
