package com.wingrdp.main

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Display-side settings: UI language, keyboard layout and auto-launched input app. */
class SettingsActivity : AppCompatActivity() {

    private data class AppEntry(
        val label: String,
        val packageName: String,
        val activityName: String,
    ) {
        override fun toString(): String = label
    }

    private lateinit var languageSpinner: Spinner
    private lateinit var layoutSpinner: Spinner
    private lateinit var inputAppSpinner: Spinner
    private lateinit var apps: List<AppEntry>

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val languageValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LANGUAGE_JAPANESE,
            AppSettings.LANGUAGE_ENGLISH,
        )
        val layoutValues = listOf(
            AppSettings.FOLLOW_SYSTEM,
            AppSettings.LAYOUT_JIS,
            AppSettings.LAYOUT_US,
        )
        apps = installedApps()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_title)
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(12))
        })

        languageSpinner = spinner(
            listOf(
                getString(R.string.settings_follow_system),
                getString(R.string.settings_language_ja),
                getString(R.string.settings_language_en),
            ),
            languageValues.indexOf(AppSettings.uiLanguage(this)).coerceAtLeast(0),
        )
        root.addView(field(getString(R.string.settings_ui_language), languageSpinner))

        layoutSpinner = spinner(
            listOf(
                getString(R.string.settings_follow_system),
                getString(R.string.settings_layout_jis),
                getString(R.string.settings_layout_us),
            ),
            layoutValues.indexOf(AppSettings.keyboardLayout(this)).coerceAtLeast(0),
        )
        root.addView(field(getString(R.string.settings_keyboard_layout), layoutSpinner))

        val appLabels = listOf(getString(R.string.settings_input_default)) + apps.map { it.toString() }
        val appIndex = apps.indexOfFirst { it.packageName == AppSettings.inputPackage(this) } + 1
        inputAppSpinner = spinner(appLabels, appIndex.coerceAtLeast(0))
        root.addView(field(getString(R.string.settings_input_app), inputAppSpinner))

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_input_hint)
            textSize = 13f
            setTextColor(Color.parseColor("#7B8894"))
            setPadding(dp(4), dp(12), dp(4), dp(24))
        })

        root.addView(Button(this).apply {
            text = getString(R.string.settings_save)
            setOnClickListener {
                AppSettings.setUiLanguage(
                    this@SettingsActivity,
                    languageValues[languageSpinner.selectedItemPosition],
                )
                AppSettings.setKeyboardLayout(
                    this@SettingsActivity,
                    layoutValues[layoutSpinner.selectedItemPosition],
                )
                val pos = inputAppSpinner.selectedItemPosition
                if (pos == 0) {
                    AppSettings.setInputPackage(this@SettingsActivity, "")
                    AppSettings.setInputActivity(this@SettingsActivity, "")
                } else {
                    val app = apps[pos - 1]
                    AppSettings.setInputPackage(this@SettingsActivity, app.packageName)
                    AppSettings.setInputActivity(this@SettingsActivity, app.activityName)
                }
                setResult(RESULT_OK)
                finish()
            }
        })

        // 横画面やソフトキーボード表示時でも全項目に到達できるようスクロール可能にする
        setContentView(ScrollView(this).apply {
            addView(root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ))
        })
    }

    private fun installedApps(): List<AppEntry> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(intent, 0)
        return infos.asSequence()
            .filter { it.activityInfo.packageName != packageName }
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name) }
            .sortedBy { it.label }
            .distinctBy { it.packageName }
            .toList()
    }

    private fun field(label: String, control: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(16), 0, 0)
        addView(TextView(this@SettingsActivity).apply {
            text = label
            textSize = 14f
            setTextColor(Color.parseColor("#B8D8FF"))
        })
        addView(control, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { setMargins(0, dp(6), 0, 0) })
    }

    private fun spinner(entries: List<String>, selected: Int) = Spinner(this).apply {
        // 既定の ArrayAdapter は黒文字のため、ダーク背景でも読める色に上書きする
        adapter = object : ArrayAdapter<String>(
            this@SettingsActivity,
            android.R.layout.simple_spinner_item,
            entries,
        ) {
            init {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }

            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup,
            ): View = (super.getView(position, convertView, parent) as TextView).apply {
                textSize = 14f
                setTextColor(Color.parseColor("#F1F5F9"))
                setPadding(dp(4), dp(8), dp(28), dp(8))
            }

            override fun getDropDownView(
                position: Int,
                convertView: View?,
                parent: ViewGroup,
            ): View = (super.getDropDownView(position, convertView, parent) as TextView).apply {
                setBackgroundColor(Color.parseColor("#202B36"))
                setTextColor(Color.parseColor("#F1F5F9"))
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
        }
        setSelection(selected)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
