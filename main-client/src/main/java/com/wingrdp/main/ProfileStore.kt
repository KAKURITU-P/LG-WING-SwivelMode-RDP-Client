package com.wingrdp.main

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/** Stores connection profiles in Android Keystore backed encrypted preferences. */
object ProfileStore {

    const val DEFAULT_PORT = 3389
    const val DEFAULT_RESOLUTION = "auto"

    data class Profile(
        val name: String,
        val host: String,
        val user: String,
        val password: String,
        val port: Int = DEFAULT_PORT,
        val domain: String = "",
        val resolution: String = DEFAULT_RESOLUTION,
    )

    /** Keeps values from older backups/profiles loadable. */
    fun normalizePort(value: Int): Int = value.coerceIn(1, 65535)

    /** Accepts "auto" or WxH within a sane range; anything else falls back to auto. */
    fun normalizeResolution(value: String): String {
        val v = value.trim()
        if (v.equals(DEFAULT_RESOLUTION, ignoreCase = true)) return DEFAULT_RESOLUTION
        val parts = v.split('x', 'X')
        if (parts.size == 2) {
            val w = parts[0].trim().toIntOrNull()
            val h = parts[1].trim().toIntOrNull()
            if (w != null && h != null && w in 320..4096 && h in 240..4096)
                return "${w}x${h}"
        }
        return DEFAULT_RESOLUTION
    }

    private const val SECURE_PREFS = "wingrdp_profiles_secure"
    private const val LEGACY_PREFS = "wingrdp_profiles"
    private const val KEY_LIST = "profiles_json"

    fun load(context: Context): MutableList<Profile> {
        val securePrefs = encryptedPreferences(context)
        migrateLegacyProfiles(context, securePrefs)
        val json = securePrefs.getString(KEY_LIST, null) ?: return mutableListOf()
        return decodeProfiles(json)
    }

    fun save(context: Context, profiles: List<Profile>) {
        val securePrefs = encryptedPreferences(context)
        val arr = JSONArray()
        for (profile in profiles) {
            arr.put(
                JSONObject().apply {
                    put("name", profile.name)
                    put("host", profile.host)
                    put("port", profile.port)
                    put("user", profile.user)
                    put("domain", profile.domain)
                    put("password", profile.password)
                    put("resolution", profile.resolution)
                }
            )
        }
        check(securePrefs.edit().putString(KEY_LIST, arr.toString()).commit()) {
            "Could not save encrypted connection profiles"
        }
    }

    private fun encryptedPreferences(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /** Copies old plaintext data first, and removes it only after the encrypted write succeeds. */
    private fun migrateLegacyProfiles(context: Context, securePrefs: SharedPreferences) {
        if (securePrefs.contains(KEY_LIST)) return

        val legacyPrefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val legacyJson = legacyPrefs.getString(KEY_LIST, null) ?: return
        check(securePrefs.edit().putString(KEY_LIST, legacyJson).commit()) {
            "Could not migrate connection profiles to encrypted storage"
        }
        check(legacyPrefs.edit().clear().commit()) {
            "Encrypted profiles were saved, but plaintext profile cleanup failed"
        }
    }

    private fun decodeProfiles(json: String): MutableList<Profile> {
        val out = mutableListOf<Profile>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val profile = arr.getJSONObject(i)
                out.add(
                    Profile(
                        name = profile.optString("name"),
                        host = profile.optString("host"),
                        port = normalizePort(profile.optInt("port", DEFAULT_PORT)),
                        user = profile.optString("user"),
                        domain = profile.optString("domain", ""),
                        password = profile.optString("password"),
                        resolution = normalizeResolution(
                            profile.optString("resolution", DEFAULT_RESOLUTION)
                        ),
                    )
                )
            }
        } catch (_: Exception) {
            // Preserve the existing behavior for malformed profile data.
        }
        return out
    }
}
