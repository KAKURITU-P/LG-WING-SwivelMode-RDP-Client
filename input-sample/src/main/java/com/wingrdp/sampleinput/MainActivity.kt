package com.wingrdp.sampleinput

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Minimal, independent client for the WingRDP Display input protocol. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private val outgoing = LinkedBlockingQueue<String>()
    @Volatile private var stopped = false
    @Volatile private var currentSocket: Socket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
        }
        status = TextView(this).apply {
            text = "Connecting to WingRDP Display…"
            textSize = 18f
            gravity = Gravity.CENTER
        }
        column.addView(status, matchWidth())
        addButton(column, "A") { sendKey(30) }
        addButton(column, "Enter") { sendKey(28) }
        addButton(column, "Left click") { send("""{"t":"tap","btn":"left"}""") }
        addButton(column, "Scroll up") { send("""{"t":"scroll","dx":0,"dy":120}""") }
        addButton(column, "Scroll down") { send("""{"t":"scroll","dx":0,"dy":-120}""") }
        setContentView(column)

        thread(name = "sample-input-client") { connectLoop() }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        }, matchWidth())
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )

    private fun sendKey(scanCode: Int) {
        send("""{"t":"key","sc":$scanCode,"down":true,"c":0,"s":0,"a":0,"w":0,"e":0}""")
        send("""{"t":"key","sc":$scanCode,"down":false,"c":0,"s":0,"a":0,"w":0,"e":0}""")
    }

    private fun send(json: String) {
        if (!stopped) outgoing.offer(json)
    }

    private fun connectLoop() {
        while (!stopped) {
            try {
                val socket = Socket()
                currentSocket = socket
                socket.connect(InetSocketAddress("127.0.0.1", 3390), 1500)
                BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)).use { writer ->
                    writeLine(writer, """{"t":"hello","app":"wingrdp-input-sample","v":1,"displayTouch":true}""")
                    setStatus("Connected to WingRDP Display")
                    while (!stopped && !socket.isClosed) {
                        val event = outgoing.poll(500, TimeUnit.MILLISECONDS) ?: continue
                        writeLine(writer, event)
                    }
                }
            } catch (_: Exception) {
                if (!stopped) setStatus("Waiting for WingRDP Display…")
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    break
                }
            } finally {
                try { currentSocket?.close() } catch (_: Exception) { }
                currentSocket = null
            }
        }
    }

    private fun writeLine(writer: BufferedWriter, line: String) {
        writer.write(line)
        writer.newLine()
        writer.flush()
    }

    private fun setStatus(value: String) {
        runOnUiThread { if (::status.isInitialized) status.text = value }
    }

    override fun onDestroy() {
        stopped = true
        try { currentSocket?.close() } catch (_: Exception) { }
        super.onDestroy()
    }
}
