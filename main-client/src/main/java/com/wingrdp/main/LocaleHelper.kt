package com.wingrdp.main

import android.content.Context
import android.os.LocaleList

/** Applies the user-selected UI language instead of relying on the device locale. */
object LocaleHelper {

    fun wrap(context: Context): Context {
        val language = AppSettings.uiLanguage(context)
        if (language == AppSettings.FOLLOW_SYSTEM) return context
        val config = context.resources.configuration
        config.setLocales(LocaleList.forLanguageTags(language))
        return context.createConfigurationContext(config)
    }
}
