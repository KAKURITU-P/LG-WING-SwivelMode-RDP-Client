package com.wingrdp.main

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.util.Date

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
    private var pendingBackupJson: String? = null

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val json = pendingBackupJson ?: return@registerForActivityResult
            pendingBackupJson = null
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, R.string.backup_exported, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.backup_error, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw IllegalArgumentException("empty file")
                val result = BackupManager.importJson(this, text)
                syncSpinnersFromSettings()
                setResult(RESULT_OK)
                val message = getString(R.string.backup_imported, result.profileCount) +
                    if (result.hadPasswords) "" else "\n\n" + getString(R.string.backup_password_hint)
                AlertDialog.Builder(this)
                    .setTitle(R.string.backup_import_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.backup_error, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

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

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_backup)
            textSize = 16f
            setTextColor(Color.parseColor("#B8D8FF"))
            setPadding(0, dp(16), 0, 0)
        })
        root.addView(actionButton(getString(R.string.backup_export)) { confirmExportBackup() })
        root.addView(actionButton(getString(R.string.backup_import)) {
            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
        })

        root.addView(actionButton(getString(R.string.settings_save)) {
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
            Toast.makeText(applicationContext, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        })

        // 横画面やソフトキーボード表示時でも全項目に到達できるようスクロール可能にする。
        // 縦画面で中身より高さが余ると ScrollView の背景（Theme.Light の白）が
        // 見えてしまうため、背景を root と同じ暗色にして全領域を埋める。
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#101418"))
            isFillViewport = true
            addView(root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ))
        })
    }

    private fun confirmExportBackup() {
        AlertDialog.Builder(this)
            .setTitle(R.string.backup_export_title)
            .setMessage(R.string.backup_export_question)
            .setPositiveButton(R.string.backup_with_password) { _, _ -> startBackupExport(true) }
            .setNegativeButton(R.string.backup_without_password) { _, _ -> startBackupExport(false) }
            .setNeutralButton(R.string.cancel, null)
            .show()
    }

    private fun startBackupExport(includePasswords: Boolean) {
        pendingBackupJson = BackupManager.exportJson(this, includePasswords)
        val name = "wingrdp-backup-" +
            DateFormat.format("yyyyMMdd-HHmmss", Date()).toString() + ".json"
        exportBackupLauncher.launch(name)
    }

    /** Reflects an imported backup in the selectors without leaving the settings screen. */
    private fun syncSpinnersFromSettings() {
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
        languageSpinner.setSelection(
            languageValues.indexOf(AppSettings.uiLanguage(this)).coerceAtLeast(0)
        )
        layoutSpinner.setSelection(
            layoutValues.indexOf(AppSettings.keyboardLayout(this)).coerceAtLeast(0)
        )
        val appIndex = apps.indexOfFirst { it.packageName == AppSettings.inputPackage(this) } + 1
        inputAppSpinner.setSelection(appIndex.coerceAtLeast(0))
    }

    private fun actionButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#2E3440"))
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnClickListener { onClick() }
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
