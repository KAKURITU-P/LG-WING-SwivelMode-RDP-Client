package com.wingrdp.main

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** Applies the saved app theme; an empty value follows the device setting. */
object ThemeHelper {
    fun apply(context: Context) {
        val mode = when (AppSettings.theme(context)) {
            AppSettings.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            AppSettings.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }
}
