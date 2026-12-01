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
}
