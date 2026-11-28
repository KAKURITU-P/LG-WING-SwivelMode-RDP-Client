package com.wingrdp.main

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/** Stores connection profiles in Android Keystore backed encrypted preferences. */
object ProfileStore {

    data class Profile(
        val name: String,
        val host: String,
        val user: String,
        val password: String,
    )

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
                    put("user", profile.user)
                    put("password", profile.password)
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
                        profile.optString("name"),
                        profile.optString("host"),
                        profile.optString("user"),
                        profile.optString("password"),
                    )
                )
            }
        } catch (_: Exception) {
            // Preserve the existing behavior for malformed profile data.
        }
        return out
    }
}
