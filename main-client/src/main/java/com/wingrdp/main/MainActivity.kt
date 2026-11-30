package com.wingrdp.main

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Build
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

class MainActivity : AppCompatActivity(), InputServer.Listener, FreerdpSession.Listener,
    DisplayManager.DisplayListener {

    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var formScroll: ScrollView
    private lateinit var formPanel: LinearLayout
    private lateinit var hostInput: EditText
    private lateinit var userInput: EditText
    private lateinit var passInput: EditText
    private lateinit var profileSpinner: android.widget.Spinner
    private lateinit var profileNameInput: EditText
    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorOverlay: CursorOverlayView
    private lateinit var rdpFrame: android.widget.FrameLayout
    private lateinit var swivelGuideOverlay: View
    private val displayManager by lazy {
        getSystemService(DISPLAY_SERVICE) as DisplayManager
    }

    private var profiles: MutableList<ProfileStore.Profile> = mutableListOf()

    private lateinit var server: InputServer
    private var session: FreerdpSession? = null

    // リモートデスクトップの解像度（接続時に SurfaceView の実サイズへ合わせる）
    private var remoteW = 1920
    private var remoteH = 1080

    // パッドの相対移動をリモートカーソル位置に変換する
    private var cursorX = remoteW / 2
    private var cursorY = remoteH / 2

    /** 前回のキー down で押した修飾キーのスキャンコード（up 時に解放する） */
    private var activeMods: List<Int> = emptyList()

    private var pendingConnect: (() -> Unit)? = null
    private var pendingRdpConnection: PendingRdpConnection? = null
    @Volatile private var displayTouchEnabled = true
    private var immersiveRdp = false
    private var padLaunchedForSession = false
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
                loadProfiles()
                val message = getString(R.string.backup_imported, result.profileCount) +
                    if (result.hadPasswords) "" else "\n\n" + getString(R.string.backup_password_hint)
                AlertDialog.Builder(this)
                    .setTitle(R.string.backup_import_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.ok) { _, _ -> recreate() }
                    .show()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.backup_error, e.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    private data class PendingRdpConnection(val host: String, val user: String, val pass: String)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        buildUi()

        server = InputServer(listener = this) { AppSettings.configJson(this) }
        server.start()
        loadProfiles()

        // 起動時: files/conn.json があればフォームに自動入力（接続は手動）
        tryLoadConnectionConfig()
    }

    private fun tryLoadConnectionConfig() {
        try {
            val f = java.io.File(filesDir, "conn.json")
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            val host = o.optString("host")
            val user = o.optString("user")
            val pass = o.optString("password")
            if (host.isEmpty() || user.isEmpty()) return
            appendLog(getString(R.string.log_conn_loaded))
            hostInput.setText(host)
            userInput.setText(user)
            passInput.setText(pass)
        } catch (e: Exception) {
            Log.e("WingRDP", "conn.json: ${e.message}")
        }
    }

    override fun onDestroy() {
        session?.disconnect()
        if (::server.isInitialized)
            server.stop()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETTINGS && resultCode == RESULT_OK) {
            // 表示言語・配列・起動アプリの変更を反映するため再生成する
            recreate()
        }
    }

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        handleDisplayTopologyChanged()
    }

    override fun onStop() {
        displayManager.unregisterDisplayListener(this)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && immersiveRdp) setRdpImmersive(true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleDisplayTopologyChanged()
    }

    override fun onDisplayAdded(displayId: Int) = handleDisplayTopologyChanged()

    override fun onDisplayChanged(displayId: Int) = handleDisplayTopologyChanged()

    override fun onDisplayRemoved(displayId: Int) = handleDisplayTopologyChanged()

    private fun setRdpImmersive(enabled: Boolean) {
        immersiveRdp = enabled
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(!enabled)
                window.insetsController?.let { controller ->
                    if (enabled) {
                        controller.hide(WindowInsets.Type.systemBars())
                        controller.systemBarsBehavior =
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        controller.show(WindowInsets.Type.systemBars())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (enabled) {
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                } else {
                    View.SYSTEM_UI_FLAG_VISIBLE
                }
            }
        } catch (e: Exception) {
            Log.w("WingRDP", "immersive mode unavailable: ${e.message}")
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(48, 40, 48, 16)
            // タップでログ表示をトグル（通常は非表示）
            setOnClickListener {
                logScroll.visibility =
                    if (logScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        titleView = title

        statusView = TextView(this).apply {
            text = getString(R.string.status_starting)
            textSize = 14f
            setTextColor(Color.parseColor("#7FE3A0"))
            setPadding(48, 0, 48, 16)
        }

        // ---- 接続フォーム ----
        fun editText(hintRes: Int, isPassword: Boolean = false) = EditText(this).apply {
            setHint(hintRes)
            textSize = 14f
            setSingleLine(true)
            setTextColor(Color.parseColor("#ECEFF4"))
            setHintTextColor(Color.parseColor("#7B8894"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor("#7B8894")
            )
            if (isPassword) {
                transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            }
        }

        hostInput = editText(R.string.hint_host)
        userInput = editText(R.string.hint_username)
        passInput = editText(R.string.hint_password, isPassword = true)

        profileNameInput = editText(R.string.hint_profile_name)

        profileSpinner = android.widget.Spinner(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.parseColor("#202B36"))
                setStroke(dp(1), Color.parseColor("#6686A3"))
                cornerRadius = dp(10).toFloat()
            }
            setPadding(dp(12), dp(4), dp(12), dp(4))
            minimumHeight = dp(48)
            adapter = createProfileAdapter(listOf(getString(R.string.profile_empty)))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    val profileIndex = position - 1
                    if (profileIndex in profiles.indices)
                        applyProfile(profiles[profileIndex])
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }

        val saveProfileButton = Button(this).apply {
            text = getString(R.string.profile_save)
            textSize = 14f
            setOnClickListener { saveProfile() }
        }

        val deleteProfileButton = Button(this).apply {
            text = getString(R.string.profile_delete)
            textSize = 14f
            setOnClickListener { deleteProfile() }
        }

        val exportBackupButton = Button(this).apply {
            text = getString(R.string.backup_export)
            textSize = 14f
            setOnClickListener { confirmExportBackup() }
        }

        val importBackupButton = Button(this).apply {
            text = getString(R.string.backup_import)
            textSize = 14f
            setOnClickListener {
                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
            }
        }

        val connectButton = Button(this).apply {
            text = getString(R.string.connect)
            textSize = 15f
            setOnClickListener {
                val h = hostInput.text.toString().trim()
                val u = userInput.text.toString().trim()
                val p = passInput.text.toString()
                if (h.isEmpty() || u.isEmpty()) {
                    appendLog(getString(R.string.error_host_user_required))
                    return@setOnClickListener
                }
                beginConnect(h, u, p)
            }
        }

        val padButton = Button(this).apply {
            text = getString(R.string.launch_pad)
            textSize = 14f
            setOnClickListener { launchPadOnSecondary() }
        }

        val updateButton = Button(this).apply {
            text = getString(R.string.check_updates)
            textSize = 14f
            setOnClickListener { checkForUpdates(this) }
        }

        val licensesButton = Button(this).apply {
            text = getString(R.string.open_source_licenses)
            textSize = 14f
            setOnClickListener { showThirdPartyLicenses() }
        }

        val settingsButton = Button(this).apply {
            text = getString(R.string.settings_title)
            textSize = 14f
            setOnClickListener {
                @Suppress("DEPRECATION")
                startActivityForResult(
                    Intent(this@MainActivity, SettingsActivity::class.java),
                    REQ_SETTINGS,
                )
            }
        }

        val profileSelector = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.parseColor("#18212A"))
                setStroke(dp(1), Color.parseColor("#35495A"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(16), dp(12), dp(16), dp(14))

            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.profile_heading)
                textSize = 16f
                setTextColor(Color.parseColor("#B8D8FF"))
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.profile_subtitle)
                textSize = 12f
                setTextColor(Color.parseColor("#AAB7C4"))
                setPadding(0, dp(2), 0, dp(4))
            })
            addView(profileSpinner)
        }

        formPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 8, 32, 8)
            addView(profileSelector)
            addView(profileNameInput)
            addView(hostInput)
            addView(userInput)
            addView(passInput)
            addView(connectButton)
            addView(saveProfileButton)
            addView(deleteProfileButton)
            addView(exportBackupButton)
            addView(importBackupButton)
            addView(padButton)
            addView(updateButton)
            addView(licensesButton)
            addView(settingsButton)
        }

        // フォームは縦画面でも見切れないようスクロール可能に
        formScroll = ScrollView(this).apply { addView(formPanel) }

        // ---- RDP 表示領域 ----
        surfaceView = SurfaceView(this).apply {
            visibility = View.GONE
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    pendingConnect?.invoke()
                    pendingConnect = null
                }
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                override fun surfaceDestroyed(holder: SurfaceHolder) {}
            })
            // 上画面のタッチ → リモートマウス（絶対座標変換）
            setOnTouchListener { v, e ->
                handleSurfaceTouch(v, e)
            }
        }

        logView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#C9D4DC"))
            setPadding(48, 16, 48, 48)
            movementMethod = android.text.method.ScrollingMovementMethod()
        }

        val logScroll = ScrollView(this).apply { addView(logView) }
        this.logScroll = logScroll

        val guideImage = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.swivel_guide)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#101418"))
        }
        val guideMessage = TextView(this).apply {
            text = getString(R.string.swivel_connected_hint)
            textSize = 18f
            gravity = android.view.Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(12), dp(20), dp(20))
            setBackgroundColor(Color.parseColor("#101418"))
        }
        swivelGuideOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#101418"))
            isClickable = true
            setOnTouchListener { _, _ -> true }
            addView(guideImage, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            addView(guideMessage, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        // RDP 画面 + カーソルオーバーレイ（SurfaceView と重ねる）
        cursorOverlay = CursorOverlayView(this)
        val frame = android.widget.FrameLayout(this).apply {
            visibility = View.GONE
            addView(surfaceView, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(cursorOverlay, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(swivelGuideOverlay, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        rdpFrame = frame

        root.addView(title)
        root.addView(statusView)
        root.addView(formScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(frame, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        // ログは通常非表示（titleView タップでトグル）
        logScroll.visibility = View.GONE
        root.addView(logScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    // ---- 接続先プロファイル ----

    private fun loadProfiles() {
        profiles = ProfileStore.load(this)
        refreshSpinner()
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

    private fun refreshSpinner() {
        val entries = if (profiles.isEmpty()) {
            listOf(getString(R.string.profile_empty))
        } else {
            listOf(getString(R.string.profile_choose)) + profiles.map { it.name }
        }
        profileSpinner.adapter = createProfileAdapter(entries)
    }

    private fun createProfileAdapter(entries: List<String>) =
        object : android.widget.ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            entries,
        ) {
            init {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }

            override fun getView(
                position: Int,
                convertView: View?,
                parent: android.view.ViewGroup,
            ): View {
                return (super.getView(position, convertView, parent) as TextView).apply {
                    textSize = 15f
                    setTextColor(Color.parseColor("#F1F5F9"))
                    setPadding(dp(4), dp(8), dp(28), dp(8))
                }
            }

            override fun getDropDownView(
                position: Int,
                convertView: View?,
                parent: android.view.ViewGroup,
            ): View {
                return (super.getDropDownView(position, convertView, parent) as TextView).apply {
                    setBackgroundColor(Color.parseColor("#202B36"))
                    setTextColor(Color.parseColor("#F1F5F9"))
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                }
            }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun checkForUpdates(button: Button) {
        button.isEnabled = false
        button.text = getString(R.string.checking_updates)
        Thread({
            val latest = runCatching { fetchLatestRelease() }
            runOnUiThread {
                button.isEnabled = true
                button.text = getString(R.string.check_updates)
                latest.onSuccess { release ->
                    val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
                    if (isNewerVersion(release.first, currentVersion)) {
                        AlertDialog.Builder(this)
                            .setTitle(getString(R.string.update_available_title))
                            .setMessage(
                                getString(R.string.update_available_message, release.first) +
                                    "\n\n" + getString(R.string.update_reinstall_notice)
                            )
                            .setPositiveButton(R.string.open_release) { _, _ ->
                                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(release.second)))
                            }
                            .setNegativeButton(R.string.not_now, null)
                            .show()
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle(R.string.up_to_date_title)
                            .setMessage(getString(R.string.up_to_date_message, currentVersion))
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    }
                }.onFailure { error ->
                    Log.w("WingRDP", "release check failed: ${error.javaClass.simpleName}")
                    AlertDialog.Builder(this)
                        .setTitle(R.string.update_error_title)
                        .setMessage(R.string.update_error_message)
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }
            }
        }, "release-check").start()
    }

    private fun showThirdPartyLicenses() {
        val notices = listOf(
            "THIRD_PARTY_NOTICES.txt",
            "FreeRDP-LICENSE.txt",
            "OpenSSL-LICENSE.txt"
        ).joinToString("\n\n") { file ->
            assets.open("third_party/$file").bufferedReader().use { it.readText() }
        }
        val content = TextView(this).apply {
            text = notices
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_source_licenses)
            .setView(scroll)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun fetchLatestRelease(): Pair<String, String> {
        val connection = URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = UPDATE_TIMEOUT_MS
            connection.readTimeout = UPDATE_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "WingRDP-Android")
            if (connection.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("GitHub returned HTTP ${connection.responseCode}")

            val release = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val tag = release.getString("tag_name").removePrefix("v")
            if (!VERSION_PATTERN.matches(tag)) throw IOException("Invalid release version")
            val url = release.getString("html_url")
            if (!url.startsWith(RELEASE_PAGE_PREFIX)) throw IOException("Invalid release URL")
            return tag to url
        } finally {
            connection.disconnect()
        }
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(version: String) = version.split('.').map(String::toInt)
        val latestParts = parts(latest)
        val currentParts = parts(current.removePrefix("v"))
        for (index in 0 until maxOf(latestParts.size, currentParts.size)) {
            val latestPart = latestParts.getOrElse(index) { 0 }
            val currentPart = currentParts.getOrElse(index) { 0 }
            if (latestPart != currentPart) return latestPart > currentPart
        }
        return false
    }

    private fun applyProfile(p: ProfileStore.Profile) {
        hostInput.setText(p.host)
        userInput.setText(p.user)
        passInput.setText(p.password)
        profileNameInput.setText(p.name)
    }

    private fun saveProfile() {
        val host = hostInput.text.toString().trim()
        val user = userInput.text.toString().trim()
        val pass = passInput.text.toString()
        if (host.isEmpty() || user.isEmpty()) {
            appendLog(getString(R.string.error_host_user_required))
            return
        }
        val name = profileNameInput.text.toString().trim().ifEmpty { host }
        val p = ProfileStore.Profile(name, host, user, pass)
        val idx = profiles.indexOfFirst { it.name == name }
        if (idx >= 0)
            profiles[idx] = p
        else
            profiles.add(p)
        ProfileStore.save(this, profiles)
        refreshSpinner()
        val pos = profiles.indexOfFirst { it.name == name }
        if (pos >= 0)
            profileSpinner.setSelection(pos + 1)
        appendLog(getString(R.string.log_profile_saved, name))
    }

    private fun deleteProfile() {
        val pos = profileSpinner.selectedItemPosition - 1
        if (pos !in profiles.indices)
            return
        val name = profiles[pos].name
        profiles.removeAt(pos)
        ProfileStore.save(this, profiles)
        refreshSpinner()
        appendLog(getString(R.string.log_profile_deleted, name))
    }

    private fun beginConnect(host: String, user: String, pass: String) {
        if (secondaryDisplay() == null) {
            pendingRdpConnection = PendingRdpConnection(host, user, pass)
            statusView.text = getString(R.string.status_waiting_for_swivel)
            return
        }
        pendingRdpConnection = null
        startRdpConnection(host, user, pass)
    }

    private fun startRdpConnection(host: String, user: String, pass: String) {
        padLaunchedForSession = false
        setRdpImmersive(true)
        // 全画面化: リモート解像度を SurfaceView の実サイズに合わせるため
        titleView.visibility = View.GONE
        statusView.visibility = View.GONE
        formScroll.visibility = View.GONE
        logScroll.visibility = View.GONE
        rdpFrame.visibility = View.VISIBLE
        surfaceView.visibility = View.VISIBLE

        surfaceView.post {
            val w = surfaceView.width
            val h = surfaceView.height
            if (w > 0 && h > 0) {
                remoteW = w
                remoteH = h
            }
            appendLog(getString(R.string.log_connect_start, host, remoteW, remoteH))
            surfaceView.holder.setFixedSize(remoteW, remoteH)
            pendingConnect = { startSession(host, user, pass) }
            if (surfaceView.holder.surface?.isValid == true) {
                pendingConnect?.invoke()
                pendingConnect = null
            }
        }
    }

    private fun startSession(host: String, user: String, pass: String) {
        // FreeRDP の settings_new は HOME 等の環境変数を要求するため
        // アプリの filesDir を渡して native 側で setenv する
        val s = FreerdpSession(host, user, pass, remoteW, remoteH,
            surfaceView.holder.surface, filesDir.absolutePath)
        s.listener = this
        s.cursorListener = cursorOverlay
        cursorOverlay.hide()
        session = s
        Thread { s.connect() }.start()
    }

    /** 上画面タッチをリモート画面のマウスイベントに変換 */
    private fun handleSurfaceTouch(v: View, e: MotionEvent): Boolean {
        if (!displayTouchEnabled) return true
        val s = session ?: return false
        if (!s.isConnected) return false
        if (v.width == 0 || v.height == 0) return false
        val x = (e.x / v.width * remoteW).toInt().coerceIn(0, remoteW - 1)
        val y = (e.y / v.height * remoteH).toInt().coerceIn(0, remoteH - 1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                s.sendMouseMove(x, y)
                s.sendButton(1, true)
            }
            MotionEvent.ACTION_MOVE -> s.sendMouseMove(x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                s.sendMouseMove(x, y)
                s.sendButton(1, false)
            }
        }
        return true
    }

    // ---- パッドイベントの転送 ----

    private fun handleInputEvent(s: FreerdpSession, o: JSONObject) {
        when (o.optString("t")) {
            "unicode" -> s.sendUnicode(o.optInt("cp"))
            "key" -> applyKey(
                s,
                sc = o.optInt("sc"),
                down = o.optBoolean("down"),
                ext = o.optInt("e") == 1,
                ctrl = o.optInt("c") == 1,
                shift = o.optInt("s") == 1,
                alt = o.optInt("a") == 1,
                win = o.optInt("w") == 1,
            )
            "mouse" -> {
                cursorX = (cursorX + o.optInt("dx") * SENSITIVITY).coerceIn(0, remoteW - 1)
                cursorY = (cursorY + o.optInt("dy") * SENSITIVITY).coerceIn(0, remoteH - 1)
                s.sendMouseMove(cursorX, cursorY)
                cursorOverlay.setPos(cursorX.toFloat(), cursorY.toFloat())
            }
            "tap" -> {
                val btn = if (o.optString("btn") == "right") 2 else 1
                s.sendButton(btn, true)
                s.sendButton(btn, false)
            }
            "btn" -> {
                val btn = if (o.optString("btn") == "right") 2 else 1
                s.sendButton(btn, o.optBoolean("down"))
            }
            "tapmod" -> {
                // 修飾キーの単発発砲（Win 2 回押し = Win 単発）
                val sc = o.optInt("sc")
                val ext = o.optInt("e") == 1
                s.sendKey(sc, true, ext)
                s.sendKey(sc, false, ext)
            }
            "disconnect" -> {
                // パッド側からの切断要求
                appendLog(getString(R.string.log_disconnect_request))
                runOnUiThread { session?.disconnect() }
            }
            "scroll" -> s.sendWheel(o.optInt("dx"), o.optInt("dy"))
        }
    }

    /**
     * 修飾キーは物理キーの down/up として注入する:
     * [Ctrl down] [Shift down] [K down] [K up] [Shift up] [Ctrl up]
     */
    private fun applyKey(
        s: FreerdpSession, sc: Int, down: Boolean, ext: Boolean,
        ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean,
    ) {
        val mods = buildList {
            if (ctrl) add(0x1D)
            if (shift) add(0x2A)
            if (alt) add(0x38)
            if (win) add(0x5B)
        }
        if (down) {
            mods.filterNot { it in activeMods }.forEach { s.sendKey(it, true, it == 0x5B) }
            activeMods = mods
            s.sendKey(sc, true, ext)
        } else {
            s.sendKey(sc, false, ext)
            if (activeMods.isNotEmpty()) {
                activeMods.forEach { s.sendKey(it, false, it == 0x5B) }
                activeMods = emptyList()
            }
        }
    }

    /**
     * WingPad（別アプリ）のランチャー Activity をセカンド画面に直接起動する。
     * WingPad 側は誤ってメイン画面で起動しても自己再配置するため保険が二重。
     */
    private fun launchPadOnSecondary() {
        val secondary = secondaryDisplay()
            ?: run {
                appendLog(getString(R.string.error_no_secondary))
                return
            }
        val pkg = AppSettings.inputPackage(this).ifEmpty { DEFAULT_INPUT_PACKAGE }
        val cls = AppSettings.inputActivity(this).ifEmpty { DEFAULT_INPUT_ACTIVITY }
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            // NEW_TASK 必須: 付けないと WingRDP のタスクに積まれ、
            // タスクごとセカンド画面へ移動してメイン画面の WingRDP が消える
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setClassName(pkg, cls)
        }
        val opts = android.app.ActivityOptions.makeBasic()
            .setLaunchDisplayId(secondary.displayId)
        startActivity(intent, opts.toBundle())
        padLaunchedForSession = true
        appendLog(getString(R.string.log_pad_launch, secondary.displayId))
    }

    private fun secondaryDisplay(): Display? = displayManager.displays.firstOrNull {
        it.displayId != Display.DEFAULT_DISPLAY && it.state == Display.STATE_ON
    }

    private fun handleDisplayTopologyChanged() {
        if (!::swivelGuideOverlay.isInitialized) return
        val secondary = secondaryDisplay()
        val pending = pendingRdpConnection
        if (secondary != null && pending != null && session == null) {
            pendingRdpConnection = null
            startRdpConnection(pending.host, pending.user, pending.pass)
            return
        }
        if (secondary != null && session?.isConnected == true && !padLaunchedForSession)
            launchPadOnSecondary()

        val showGuide = secondary == null && session?.isConnected == true
        swivelGuideOverlay.visibility = if (showGuide) View.VISIBLE else View.GONE
    }

    private fun appendLog(line: String) {
        val time = DateFormat.getTimeFormat(this).format(Date())
        logView.append("[$time] $line\n")
        Log.d("WingRDP", line)
    }

    // ---- FreerdpSession.Listener ----

    override fun onConnected() = runOnUiThread {
        appendLog(getString(R.string.log_connected))
        handleDisplayTopologyChanged()
    }

    override fun onDisconnected(reason: String) = runOnUiThread {
        appendLog(getString(R.string.log_disconnected, reason))
        pendingRdpConnection = null
        padLaunchedForSession = false
        setRdpImmersive(false)
        surfaceView.visibility = View.GONE
        rdpFrame.visibility = View.GONE
        titleView.visibility = View.VISIBLE
        statusView.visibility = View.VISIBLE
        formScroll.visibility = View.VISIBLE
        logScroll.visibility = View.GONE
        session = null
        statusView.text = getString(R.string.status_server_waiting, InputServer.PORT)
        handleDisplayTopologyChanged()
    }

    // ---- InputServer.Listener ----

    override fun onListening() = runOnUiThread {
        statusView.text = getString(R.string.status_server_waiting, InputServer.PORT)
    }

    override fun onClientConnected() = runOnUiThread {
        appendLog(getString(R.string.log_pad_connected))
    }

    override fun onClientDisconnected() = runOnUiThread {
        appendLog(getString(R.string.log_pad_disconnected))
    }

    override fun onEvent(json: String) {
        try {
            val event = JSONObject(json)
            when (event.optString("t")) {
                "hello" -> displayTouchEnabled = event.optBoolean("displayTouch", true)
                "display_touch" -> {
                    displayTouchEnabled = event.optBoolean("enabled", true)
                    runOnUiThread {
                        val state = getString(
                            if (displayTouchEnabled) R.string.touch_on else R.string.touch_off
                        )
                        appendLog(getString(R.string.log_display_touch, state))
                    }
                }
                else -> {
                    val s = session
                    if (s != null && s.isConnected) {
                        handleInputEvent(s, event)
                    } else {
                        runOnUiThread { appendLog(formatEvent(json)) }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("WingRDP", "event parse: ${e.message}")
        }
    }

    override fun onError(message: String) = runOnUiThread {
        statusView.text = getString(R.string.status_server_error, message)
        statusView.setTextColor(Color.parseColor("#E37F7F"))
    }

    private fun formatEvent(json: String): String {
        return try {
            val o = JSONObject(json)
            when (o.optString("t")) {
                "hello" -> "hello (app=${o.optString("app")} v=${o.optInt("v")})"
                "key" -> {
                    val mods = buildString {
                        if (o.optInt("c") == 1) append("Ctrl+")
                        if (o.optInt("s") == 1) append("Shift+")
                        if (o.optInt("a") == 1) append("Alt+")
                        if (o.optInt("w") == 1) append("Win+")
                    }
                    "KEY  ${mods}sc=0x%02X ${if (o.optBoolean("down")) "↓" else "↑"}"
                        .format(o.optInt("sc"))
                }
                "mouse" -> "MOUSE dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                "tap" -> "TAP ${o.optString("btn")}"
                "btn" -> "BTN ${o.optString("btn")} ${if (o.optBoolean("down")) "↓" else "↑"}"
                "scroll" -> "SCROLL dx=${o.optInt("dx")} dy=${o.optInt("dy")}"
                else -> json
            }
        } catch (_: Exception) {
            json
        }
    }

    companion object {
        /** パッドの相対移動 → リモートカーソルの係数（実機で調整） */
        private const val SENSITIVITY = 2
        private const val TAG = "WingRDP"
        private const val REQ_SETTINGS = 1001
        private const val DEFAULT_INPUT_PACKAGE = "com.wingrdp.pad"
        private const val DEFAULT_INPUT_ACTIVITY = "com.wingrdp.pad.MainActivity"
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/latest"
        private const val RELEASE_PAGE_PREFIX =
            "https://github.com/KAKURITU-P/LG-WING-SwivelMode-RDP-Client/releases/"
        private const val UPDATE_TIMEOUT_MS = 7000
        private val VERSION_PATTERN = Regex("^\\d+(\\.\\d+)*$")
    }
}
