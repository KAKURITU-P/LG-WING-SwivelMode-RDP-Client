package com.wingrdp.pad

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** Applies the display app's theme preference; empty follows the device. */
object ThemeHelper {
    const val KEY_THEME = "theme"

    fun apply(context: Context) {
        val theme = context.getSharedPreferences("wingrdp_pad_settings", Context.MODE_PRIVATE)
            .getString(KEY_THEME, "") ?: ""
        val mode = when (theme) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }
}
