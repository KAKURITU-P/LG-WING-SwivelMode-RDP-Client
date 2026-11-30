package com.wingrdp.main

import android.content.Context
import org.json.JSONObject

/**
 * Display-side settings. UI language and keyboard layout are pushed to the
 * connected input client as a `config` event. Display touch and haptics stay
 * on the input app so they can be toggled from its status row.
 */
object AppSettings {

    const val FOLLOW_SYSTEM = ""
    const val LANGUAGE_JAPANESE = "ja"
    const val LANGUAGE_ENGLISH = "en"
    const val LAYOUT_JIS = "jis"
    const val LAYOUT_US = "us"

    private const val PREFS = "wingrdp_settings"
    private const val KEY_UI_LANGUAGE = "ui_language"
    private const val KEY_KEYBOARD_LAYOUT = "keyboard_layout"
    private const val KEY_INPUT_PACKAGE = "input_package"
    private const val KEY_INPUT_ACTIVITY = "input_activity"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun uiLanguage(context: Context): String =
        prefs(context).getString(KEY_UI_LANGUAGE, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun setUiLanguage(context: Context, value: String) =
        prefs(context).edit().putString(KEY_UI_LANGUAGE, value).commit()

    fun keyboardLayout(context: Context): String =
        prefs(context).getString(KEY_KEYBOARD_LAYOUT, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun setKeyboardLayout(context: Context, value: String) =
        prefs(context).edit().putString(KEY_KEYBOARD_LAYOUT, value).commit()

    /** Empty means fall back to the bundled WingRDP Input app. */
    fun inputPackage(context: Context): String =
        prefs(context).getString(KEY_INPUT_PACKAGE, "") ?: ""

    fun setInputPackage(context: Context, value: String) =
        prefs(context).edit().putString(KEY_INPUT_PACKAGE, value).commit()

    /** Empty means fall back to the bundled WingRDP Input launcher. */
    fun inputActivity(context: Context): String =
        prefs(context).getString(KEY_INPUT_ACTIVITY, "") ?: ""

    fun setInputActivity(context: Context, value: String) =
        prefs(context).edit().putString(KEY_INPUT_ACTIVITY, value).commit()

    /** Sent to the input client immediately after it connects. */
    fun configJson(context: Context): String = JSONObject().apply {
        put("t", "config")
        put("v", 1)
        put("uiLanguage", uiLanguage(context))
        put("keyboardLayout", keyboardLayout(context))
    }.toString()
}
