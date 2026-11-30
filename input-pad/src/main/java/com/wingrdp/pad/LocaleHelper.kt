package com.wingrdp.pad

import android.content.Context
import android.os.LocaleList

/** Applies the UI language received from WingRDP Display. */
object LocaleHelper {

    const val FOLLOW_SYSTEM = ""
    const val LANGUAGE_JAPANESE = "ja"
    const val LANGUAGE_ENGLISH = "en"
    const val KEY_UI_LANGUAGE = "ui_language"

    private const val PREFS = "wingrdp_pad_settings"

    fun uiLanguage(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_UI_LANGUAGE, FOLLOW_SYSTEM) ?: FOLLOW_SYSTEM

    fun wrap(context: Context): Context {
        val language = uiLanguage(context)
        if (language == FOLLOW_SYSTEM) return context
        val config = context.resources.configuration
        config.setLocales(LocaleList.forLanguageTags(language))
        return context.createConfigurationContext(config)
    }
}
