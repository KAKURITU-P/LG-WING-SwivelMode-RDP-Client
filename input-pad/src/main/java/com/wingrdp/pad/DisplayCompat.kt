package com.wingrdp.pad

import android.app.Activity
import android.os.Build
import android.view.Display
import android.view.WindowManager

/** Gets the display associated with an Activity on both API 28-29 and API 30+. */
object DisplayCompat {
    @Suppress("DEPRECATION")
    fun displayId(activity: Activity): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            activity.windowManager.defaultDisplay.displayId
        }

    /**
     * サブ画面ではフォーカスを取らない。フォーカス可能なウィンドウがあると、
     * パッドに指を触れるたびに入力フォーカスがサブ画面へ移り、メイン画面の
     * ウィンドウがタッチを受け付けなくなる（Android 操作モードの注入クリックや
     * スクロールが破棄される）。パッドはタッチだけで動くためフォーカスは不要。
     */
    fun keepFocusOnMainDisplay(activity: Activity) {
        if (displayId(activity) == Display.DEFAULT_DISPLAY) return
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }
}
