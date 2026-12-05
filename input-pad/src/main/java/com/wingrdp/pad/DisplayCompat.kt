package com.wingrdp.pad

import android.app.Activity
import android.os.Build
import android.view.Display

/** Gets the display associated with an Activity on both API 28-29 and API 30+. */
object DisplayCompat {
    @Suppress("DEPRECATION")
    fun displayId(activity: Activity): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            activity.windowManager.defaultDisplay.displayId
        }

    // サブ画面のパッドはフォーカスを取る（フォーカスが無いとナビバーを隠せず、
    // 下端のトラックパッドでホームジェスチャを誤るため）。Android 操作モードの
    // キー入力はメイン画面 (display 0) を明示して注入し、マウスは既定ディスプレイに
    // 紐づくので、パッドにフォーカスが移ってもメイン画面の操作は影響を受けない。
}
