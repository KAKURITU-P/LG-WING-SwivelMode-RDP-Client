package com.wingrdp.main

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Binder endpoint for the official WingPad.
 *
 * Cross-app abstract LocalSockets are blocked by SELinux MCS on modern Android,
 * so the official input channel uses a bound service protected by a signature
 * permission instead. Only apps signed with the same certificate can bind, and
 * the messages carry the same JSON lines the socket server used.
 *
 * The service validates nothing per-message: the signature permission on the
 * service declaration is enforced by the system at bind time, and the calling
 * app cannot spoof its signing certificate.
 */
class PadInputService : Service() {

    private val clients = CopyOnWriteArrayList<Messenger>()

    private val thread = HandlerThread("pad-input-service").apply { start() }

    private val handler = object : Handler(thread.looper) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                MSG_REGISTER -> {
                    val reply = msg.replyTo ?: return
                    if (clients.none { it.binder === reply.binder }) {
                        clients.add(reply)
                        PadInputBridge.sink?.onPadConnected()
                        sendConfig(reply)
                    }
                }
                MSG_UNREGISTER -> {
                    val reply = msg.replyTo ?: return
                    if (clients.removeAll { it.binder === reply.binder }) {
                        PadInputBridge.sink?.onPadDisconnected()
                    }
                }
                MSG_EVENT -> {
                    val json = msg.data.getString(KEY_JSON) ?: return
                    PadInputBridge.sink?.onPadEvent(json)
                }
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    override fun onDestroy() {
        if (running === this) running = null
        thread.quitSafely()
        clients.clear()
        super.onDestroy()
    }

    private fun sendConfig(target: Messenger) {
        try {
            val msg = Message.obtain(null, MSG_CONFIG)
            msg.data = Bundle().apply {
                putString(KEY_JSON, AppSettings.configJson(this@PadInputService))
            }
            target.send(msg)
        } catch (_: RemoteException) {
        }
    }

    /** 接続中のパッド全員に設定を送り直す（Android 操作の ON/OFF で配列を切り替えるときに使う） */
    companion object {
        @Volatile
        private var running: PadInputService? = null

        fun pushConfig() {
            val service = running ?: return
            service.handler.post { service.clients.forEach { service.sendConfig(it) } }
        }

        const val ACTION = "com.wingrdp.main.PAD_INPUT"
        const val MSG_REGISTER = 1
        const val MSG_UNREGISTER = 2
        const val MSG_EVENT = 3
        const val MSG_CONFIG = 4
        const val KEY_JSON = "json"
    }
}
