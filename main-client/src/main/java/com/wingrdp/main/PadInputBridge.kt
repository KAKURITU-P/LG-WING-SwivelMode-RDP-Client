package com.wingrdp.main

/**
 * In-process hand-off between [PadInputService] and the running MainActivity.
 * Both live in the same app process, so a plain singleton is enough.
 *
 * The service writes to this sink from its own worker thread, so the sink must
 * be safe to call off the UI thread (MainActivity hops to the UI thread for UI
 * updates).
 */
object PadInputBridge {
    interface Sink {
        fun onPadConnected()
        fun onPadDisconnected()
        fun onPadEvent(json: String)
    }

    @Volatile
    var sink: Sink? = null
}
