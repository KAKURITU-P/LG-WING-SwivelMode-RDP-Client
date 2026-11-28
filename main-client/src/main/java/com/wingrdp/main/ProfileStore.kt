package com.wingrdp.main

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 接続先プロファイルの保存/読み込み。
 * 保存は端末内 SharedPreferences（平文）。Phase 4 で暗号化に移行予定。
 */
object ProfileStore {

    data class Profile(
        val name: String,
        val host: String,
        val user: String,
        val password: String,
    )

    private const val PREFS = "wingrdp_profiles"
    private const val KEY_LIST = "profiles_json"

    fun load(context: Context): MutableList<Profile> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_LIST, null) ?: return mutableListOf()
        val out = mutableListOf<Profile>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Profile(
                        o.optString("name"),
                        o.optString("host"),
                        o.optString("user"),
                        o.optString("password"),
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun save(context: Context, profiles: List<Profile>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray()
        for (p in profiles) {
            arr.put(
                JSONObject().apply {
                    put("name", p.name)
                    put("host", p.host)
                    put("user", p.user)
                    put("password", p.password)
                }
            )
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply()
    }
}
