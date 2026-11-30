package com.wingrdp.main

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports connection presets and Display settings to a portable JSON backup.
 *
 * Passwords are optional: a backup without them is safe to store in a normal
 * file, while a backup with them contains credentials in plain text.
 */
object BackupManager {

    private const val BACKUP_TYPE = "wingrdp-backup"
    private const val VERSION = 1

    data class Imported(val profileCount: Int, val hadPasswords: Boolean)

    fun exportJson(context: Context, includePasswords: Boolean): String {
        val profiles = JSONArray()
        ProfileStore.load(context).forEach { profile ->
            profiles.put(
                JSONObject().apply {
                    put("name", profile.name)
                    put("host", profile.host)
                    put("user", profile.user)
                    if (includePasswords) put("password", profile.password)
                }
            )
        }

        val settings = JSONObject().apply {
            put("uiLanguage", AppSettings.uiLanguage(context))
            put("keyboardLayout", AppSettings.keyboardLayout(context))
            put("inputPackage", AppSettings.inputPackage(context))
            put("inputActivity", AppSettings.inputActivity(context))
        }

        return JSONObject().apply {
            put("t", BACKUP_TYPE)
            put("v", VERSION)
            put("includePasswords", includePasswords)
            put("settings", settings)
            put("profiles", profiles)
        }.toString(2)
    }

    fun importJson(context: Context, json: String): Imported {
        val root = JSONObject(json)
        require(root.optString("t") == BACKUP_TYPE) { "Not a WingRDP backup" }
        require(root.optInt("v") == VERSION) { "Unsupported backup version" }

        val imported = mutableListOf<ProfileStore.Profile>()
        val array = root.optJSONArray("profiles") ?: JSONArray()
        var hadPasswords = false
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val name = item.optString("name").trim()
            val host = item.optString("host").trim()
            if (name.isEmpty() || host.isEmpty()) continue
            val password = item.optString("password")
            if (password.isNotEmpty()) hadPasswords = true
            imported.add(
                ProfileStore.Profile(
                    name = name,
                    host = host,
                    user = item.optString("user"),
                    password = password,
                )
            )
        }
        ProfileStore.save(context, imported)

        root.optJSONObject("settings")?.let { settings ->
            AppSettings.setUiLanguage(
                context,
                settings.optString("uiLanguage", AppSettings.FOLLOW_SYSTEM),
            )
            AppSettings.setKeyboardLayout(
                context,
                settings.optString("keyboardLayout", AppSettings.FOLLOW_SYSTEM),
            )
            AppSettings.setInputPackage(context, settings.optString("inputPackage", ""))
            AppSettings.setInputActivity(context, settings.optString("inputActivity", ""))
        }

        return Imported(imported.size, hadPasswords)
    }
}
