package com.wingrdp.pad

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Client for the Display input service.
 *
 * The official build talks to the Display app over a signature-protected bound
 * service (Messenger), because cross-app abstract LocalSockets are blocked by
 * SELinux MCS on modern Android. UI-thread calls only enqueue events; Binder
 * I/O runs on a worker thread. Server-initiated `config` messages are delivered
 * through [onConfig].
 */
class PadClient(
    context: Context,
    initialDisplayTouchEnabled: Boolean = true,
    private val onState: (ConnectionState) -> Unit,
    private val onConfig: (String) -> Unit = {},
) {

    enum class ConnectionState { CONNECTING, CONNECTED, RETRYING }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val outQueue = LinkedBlockingQueue<String>()

    @Volatile
    private var service: Messenger? = null

    @Volatile
    private var connected = false

    @Volatile
    private var stopped = false

    @Volatile
    private var bound = false

    @Volatile
    private var displayTouchEnabled = initialDisplayTouchEnabled

    private val replyHandler = Handler(Looper.getMainLooper()) { msg ->
        if (msg.what == MSG_CONFIG) {
            val json = msg.data?.getString(KEY_JSON)
            if (!json.isNullOrBlank()) onConfig(json)
            true
        } else {
            false
        }
    }
    private val replyMessenger = Messenger(replyHandler)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (stopped || binder == null) return
            val messenger = Messenger(binder)
            service = messenger
            bound = true
            val register = Message.obtain(null, MSG_REGISTER).apply {
                replyTo = replyMessenger
            }
            try {
                messenger.send(register)
                messenger.send(message(EventJson.hello(displayTouchEnabled)))
            } catch (e: RemoteException) {
                service = null
                connected = false
                onState(ConnectionState.RETRYING)
                scheduleBind(REBIND_DELAY_MS)
                return
            }
            connected = true
            onState(ConnectionState.CONNECTED)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // The binding stays registered, so Android reconnects on its own
            // and calls onServiceConnected again once the process is back.
            service = null
            connected = false
            if (!stopped) onState(ConnectionState.RETRYING)
        }

        override fun onBindingDied(name: ComponentName?) {
            // Fired when the Display package is updated or re-installed. The
            // old binding is dead and Android will not revive it, so drop the
            // connection and bind again from scratch.
            service = null
            connected = false
            if (!stopped) {
                onState(ConnectionState.RETRYING)
                scheduleRebind(REBIND_AFTER_UPDATE_MS)
            }
        }
    }

    fun start() {
        stopped = false
        thread(name = "pad-client-writer") { writerLoop() }
        mainHandler.post { bindIfNeeded() }
    }

    fun stop() {
        stopped = true
        connected = false
        outQueue.offer("") // wake the writer loop
        mainHandler.removeCallbacks(bindRunnable)
        mainHandler.removeCallbacks(rebindRunnable)
        if (bound) {
            try {
                val unregister = Message.obtain(null, MSG_UNREGISTER).apply {
                    replyTo = replyMessenger
                }
                service?.send(unregister)
            } catch (_: RemoteException) {
            }
            try {
                appContext.unbindService(connection)
            } catch (_: Exception) {
            }
            bound = false
        }
        service = null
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

    private fun bindIfNeeded() {
        if (stopped || bound) return
        onState(ConnectionState.CONNECTING)
        val intent = Intent().apply {
            component = ComponentName(DISPLAY_PACKAGE, DISPLAY_SERVICE)
        }
        val ok = try {
            appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "bindService failed: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
        if (ok) {
            bound = true
        } else {
            onState(ConnectionState.RETRYING)
            scheduleBind(REBIND_DELAY_MS)
        }
    }

    private fun scheduleBind(delayMs: Long) {
        if (stopped) return
        mainHandler.removeCallbacks(bindRunnable)
        mainHandler.postDelayed(bindRunnable, delayMs)
    }

    private fun scheduleRebind(delayMs: Long = REBIND_DELAY_MS) {
        if (stopped) return
        mainHandler.removeCallbacks(rebindRunnable)
        mainHandler.postDelayed(rebindRunnable, delayMs)
    }

    /** Drops the current binding (dead after a package update) and binds again. */
    private fun forceRebind() {
        if (stopped) return
        if (bound) {
            try {
                appContext.unbindService(connection)
            } catch (_: Exception) {
            }
            bound = false
        }
        bindIfNeeded()
    }

    private val bindRunnable = Runnable { bindIfNeeded() }

    private val rebindRunnable = Runnable { forceRebind() }

    private fun writerLoop() {
        while (!stopped) {
            val line = outQueue.poll(500, TimeUnit.MILLISECONDS) ?: continue
            if (line.isEmpty()) continue
            if (!connected) continue
            val target = service ?: continue
            try {
                target.send(message(line))
            } catch (e: Exception) {
                android.util.Log.e(
                    TAG,
                    "send failed: ${e.javaClass.simpleName}: ${e.message}",
                )
                service = null
                connected = false
                mainHandler.post { scheduleRebind() }
            }
        }
    }

    private fun message(json: String): Message =
        Message.obtain(null, MSG_EVENT).apply {
            data = Bundle().apply { putString(KEY_JSON, json) }
        }

    companion object {
        private const val DISPLAY_PACKAGE = "com.wingrdp.main"
        private const val DISPLAY_SERVICE = "com.wingrdp.main.PadInputService"
        private const val REBIND_DELAY_MS = 2000L
        private const val REBIND_AFTER_UPDATE_MS = 500L
        private const val MSG_REGISTER = 1
        private const val MSG_UNREGISTER = 2
        private const val MSG_EVENT = 3
        private const val MSG_CONFIG = 4
        private const val KEY_JSON = "json"
        private const val TAG = "WingPad"
    }
}
