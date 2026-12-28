package com.defaria.mytv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private data class TvApp(
        val label: String,
        val packageName: String,
    )

    private data class WeatherLocation(
        val name: String,
        val lat: Double,
        val lon: Double,
    )

    private fun defaultPinnedPackages(): List<String> {
        val candidates = listOf(
            listOf("com.google.android.youtube.tv", "com.amazon.firetv.youtube"),
            listOf("org.litefin.app"),
            listOf("org.jellyfin.androidtv"),
            listOf("com.jellywatch.tv"),
            listOf("com.plexapp.android"),
            listOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod"),
        )
        return candidates.mapNotNull { group ->
            group.firstOrNull { resolveTvApp(it) != null }
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: SharedPreferences
    private lateinit var appGridContainer: LinearLayout

    private var firstCard: View? = null
    private lateinit var primaryWeatherBox: LinearLayout
    private lateinit var primaryWeatherLine1: TextView
    private lateinit var primaryWeatherLine2: TextView
    private lateinit var secondaryWeatherBox: LinearLayout
    private lateinit var secondaryWeatherLine1: TextView
    private lateinit var secondaryWeatherLine2: TextView

    private lateinit var backdropA: ImageView
    private lateinit var backdropB: ImageView
    private var activeBackdropIsA = false

    private var backdropFiles: List<File> = emptyList()
    private var backdropIndex = 0

    private val weatherRefreshRunnable = object : Runnable {
        override fun run() {
            refreshAllWeather()
            mainHandler.postDelayed(this, WEATHER_REFRESH_MS)
        }
    }

    private val slideshowRunnable = object : Runnable {
        override fun run() {
            advanceBackdrop()
            mainHandler.postDelayed(this, SLIDESHOW_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        setContentView(buildRootView())
        startService(Intent(this, DoorbellOverlayService::class.java))
        rebuildAppGrid()
        mainHandler.post(weatherRefreshRunnable)
        loadBackdropCatalogAndStart()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(weatherRefreshRunnable)
        mainHandler.removeCallbacks(slideshowRunnable)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        firstCard?.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun buildRootView(): View {
        val rootFrame = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_gradient)
        }

        backdropA = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        backdropB = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        rootFrame.addView(backdropA)
        rootFrame.addView(backdropB)

        val scrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#8C090D16"),
                    Color.parseColor("#55090D16"),
                    Color.parseColor("#BA090D16"),
                ),
            )
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        rootFrame.addView(scrim)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(44), dp(30), dp(44), dp(28))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        content.addView(buildHeader())

        content.addView(
            View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                )
            },
        )

        appGridContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        content.addView(appGridContainer)

        content.addView(
            View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    0.25f,
                )
            },
        )

        content.addView(buildFooter())
        rootFrame.addView(content)
        return rootFrame
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }

        val title = TextView(this).apply {
            text = "Andrew DeFaria's"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            text = "Crap-Free / Ad-Free / Tracker-Free Launcher"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val versionLabel = TextView(this).apply {
            val vName = try {
                packageManager.getPackageInfo(packageName, 0).versionName
            } catch (_: Exception) {
                ""
            }
            text = if (vName.isNullOrBlank()) "" else "v$vName"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }

        titleBox.addView(title)
        titleBox.addView(subtitle)
        titleBox.addView(versionLabel)

        secondaryWeatherBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            visibility = View.GONE
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.weather_box_bg)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(12)
            }
            setOnClickListener { openWeatherDetail(isPrimary = false) }
        }
        secondaryWeatherLine1 = TextView(this).apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        secondaryWeatherLine2 = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        secondaryWeatherBox.addView(secondaryWeatherLine1)
        secondaryWeatherBox.addView(secondaryWeatherLine2)

        primaryWeatherBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.weather_box_bg)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(16)
            }
            setOnClickListener { openWeatherDetail(isPrimary = true) }
        }
        primaryWeatherLine1 = TextView(this).apply {
            text = "Weather..."
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        primaryWeatherLine2 = TextView(this).apply {
            text = "San Marcos"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        primaryWeatherBox.addView(primaryWeatherLine1)
        primaryWeatherBox.addView(primaryWeatherLine2)

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.weather_box_bg)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { openAgendaDetail() }
        }
        val timeClock = TextClock(this).apply {
            format12Hour = "h:mm a"
            format24Hour = "HH:mm"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val dateClock = TextClock(this).apply {
            format12Hour = "EEE, MMM d"
            format24Hour = "EEE, MMM d"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        clockBox.addView(timeClock)
        clockBox.addView(dateClock)

        header.addView(titleBox)
        header.addView(secondaryWeatherBox)
        header.addView(primaryWeatherBox)
        header.addView(clockBox)
        return header
    }

    private fun getPinnedPackages(): List<String> {
        val raw = prefs.getString(KEY_PINNED_PACKAGES, null)
        if (raw.isNullOrBlank()) {
            return defaultPinnedPackages()
        }
        val list = mutableListOf<String>()
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            list.add(arr.getString(i))
        }
        return list
    }

    private fun savePinnedPackages(packages: List<String>) {
        val arr = JSONArray()
        packages.forEach { arr.put(it) }
        prefs.edit().putString(KEY_PINNED_PACKAGES, arr.toString()).apply()
        rebuildAppGrid()
    }

    private fun resolveTvApp(packageName: String): TvApp? {
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            val label = packageManager.getApplicationLabel(info).toString()
            TvApp(label, packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun rebuildAppGrid() {
        appGridContainer.removeAllViews()
        firstCard = null

        val pinnedApps = getPinnedPackages().mapNotNull { resolveTvApp(it) }
        if (pinnedApps.isEmpty()) {
            val emptyHint = TextView(this).apply {
                text = "No apps pinned. Select Customize below to add apps."
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            }
            appGridContainer.addView(emptyHint)
            return
        }

        val columns = when (pinnedApps.size) {
            in 1..5 -> pinnedApps.size
            6 -> 3
            7, 8 -> 4
            else -> GRID_COLUMNS
        }
        val rows = pinnedApps.chunked(columns)
        rows.forEachIndexed { rowIndex, rowApps ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (rowIndex > 0) topMargin = dp(8)
                }
            }

            rowApps.forEachIndexed { colIndex, app ->
                val isLastInRow = colIndex == rowApps.lastIndex
                val card = buildAppCard(app, isLastInRow)
                if (rowIndex == 0 && colIndex == 0) {
                    firstCard = card
                }
                rowLayout.addView(card)
            }

            appGridContainer.addView(rowLayout)
        }

        firstCard?.requestFocus()
    }

    private fun buildAppCard(app: TvApp, isLastInRow: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(12), dp(12), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(146), dp(112)).apply {
                if (!isLastInRow) marginEnd = dp(14)
            }
            setOnFocusChangeListener { v, hasFocus ->
                val scale = if (hasFocus) 1.07f else 1.0f
                v.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
            }
            setOnClickListener {
                launchApp(app.packageName, app.label)
            }
            setOnLongClickListener {
                showCardActionsDialog(app)
                true
            }
        }

        val artwork = loadAppArtwork(app.packageName)
        val iconView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(106), dp(58))
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (artwork != null) {
                setImageDrawable(artwork)
            }
        }

        val labelView = TextView(this).apply {
            text = app.label
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
            }
        }

        card.addView(iconView)
        card.addView(labelView)
        return card
    }

    private fun showCardActionsDialog(app: TvApp) {
        val current = getPinnedPackages().toMutableList()
        val idx = current.indexOf(app.packageName)
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        options.add("Open ${app.label}")
        actions.add { launchApp(app.packageName, app.label) }

        if (idx > 0) {
            options.add("Move Left")
            actions.add {
                current[idx] = current[idx - 1].also { current[idx - 1] = current[idx] }
                savePinnedPackages(current)
            }
        }
        if (idx in 0 until current.lastIndex) {
            options.add("Move Right")
            actions.add {
                current[idx] = current[idx + 1].also { current[idx + 1] = current[idx] }
                savePinnedPackages(current)
            }
        }
        if (idx >= 0) {
            options.add("Remove from Home")
            actions.add {
                current.removeAt(idx)
                savePinnedPackages(current)
            }
        }

        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options.toTypedArray()) { _, which ->
                actions[which].invoke()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildFooter(): View {
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val customizeBtn = buildPillButton("Customize") {
            showCustomizeDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
        }

        val nextPhotoBtn = buildPillButton("Next Photo") {
            mainHandler.removeCallbacks(slideshowRunnable)
            advanceBackdrop()
            mainHandler.postDelayed(slideshowRunnable, SLIDESHOW_INTERVAL_MS)
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
        }

        val allAppsBtn = buildPillButton("All Apps") {
            showAllAppsDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
        }

        val settingsBtn = buildPillButton("Settings") {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }

        footer.addView(customizeBtn)
        footer.addView(nextPhotoBtn)
        footer.addView(allAppsBtn)
        footer.addView(settingsBtn)
        return footer
    }

    private fun showCustomizeDialog() {
        val options = arrayOf(
            "Add / Remove Home Apps",
            "Remap Remote Buttons",
            "Test Front Door PiP",
            "Set Primary Weather Location",
            "Set Secondary Weather Location",
            "Remove Secondary Weather Location",
            "Home Assistant Settings",
        )
        AlertDialog.Builder(this)
            .setTitle("Customize")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showManageHomeAppsDialog()
                    1 -> showRemapButtonsDialog()
                    2 -> startService(
                        Intent(this, DoorbellOverlayService::class.java).apply {
                            action = DoorbellOverlayService.ACTION_SHOW_DOORBELL
                        },
                    )
                    3 -> showWeatherLocationPrompt(isPrimary = true)
                    4 -> showWeatherLocationPrompt(isPrimary = false)
                    5 -> {
                        clearWeatherLocation(isPrimary = false)
                        refreshAllWeather()
                    }
                    6 -> HomeAssistantClient.showConfigDialog(this, prefs)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showRemapButtonsDialog() {
        val serviceEnabled = RemoteButtonService.isServiceEnabled(this)
        val mappings = RemoteButtonService.getMappings(this).entries.toList()
        val items = mutableListOf<String>()
        if (!serviceEnabled) {
            items.add("⚠ Accessibility Service is OFF — Enable to use mappings")
        }
        items.add("+ Map New Remote Button")
        mappings.forEach { (keyCode, pkg) ->
            val appName = resolveTvApp(pkg)?.label ?: pkg
            items.add("${RemoteButtonService.formatKeyName(keyCode)} → $appName")
        }

        val mappingOffset = if (serviceEnabled) 1 else 2
        AlertDialog.Builder(this)
            .setTitle("Remote Button Mappings")
            .setItems(items.toTypedArray()) { _, which ->
                if (!serviceEnabled && which == 0) {
                    promptEnableAccessibilityService()
                } else if (which == mappingOffset - 1) {
                    captureRemoteButton()
                } else {
                    val (keyCode, pkg) = mappings[which - mappingOffset]
                    val appName = resolveTvApp(pkg)?.label ?: pkg
                    AlertDialog.Builder(this)
                        .setTitle(RemoteButtonService.formatKeyName(keyCode))
                        .setMessage("Currently launches: $appName")
                        .setPositiveButton("Change App") { _, _ ->
                            chooseAppForKeyCode(keyCode)
                        }
                        .setNegativeButton("Remove") { _, _ ->
                            RemoteButtonService.removeMapping(this, keyCode)
                            showRemapButtonsDialog()
                        }
                        .setNeutralButton("Cancel", null)
                        .show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun promptEnableAccessibilityService() {
        AlertDialog.Builder(this)
            .setTitle("Accessibility Service Disabled")
            .setMessage(
                "MyTV Remote Button Remapper is currently disabled in Android Accessibility settings. " +
                    "Enable it in Settings → Accessibility, or via ADB:\n\n" +
                    "adb shell settings put secure enabled_accessibility_services " +
                    "com.defaria.mytv/com.defaria.mytv.RemoteButtonService",
            )
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Could not open Accessibility Settings",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun captureRemoteButton() {
        if (!RemoteButtonService.isServiceEnabled(this)) {
            promptEnableAccessibilityService()
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Press Remote Button")
            .setMessage("Press the button on your remote (Star, Free TV, YouTube, Netflix, Disney+, etc.) that you want to remap.")
            .setNegativeButton("Cancel") { _, _ ->
                RemoteButtonService.captureListener = null
            }
            .setOnCancelListener {
                RemoteButtonService.captureListener = null
            }
            .create()

        RemoteButtonService.captureListener = { keyCode ->
            dialog.dismiss()
            chooseAppForKeyCode(keyCode)
        }
        dialog.show()
    }

    private fun chooseAppForKeyCode(keyCode: Int) {
        val launchable = getAllLaunchableApps()
        val labels = launchable.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Map ${RemoteButtonService.formatKeyName(keyCode)} to:")
            .setItems(labels) { _, which ->
                val chosen = launchable[which]
                RemoteButtonService.setMapping(this, keyCode, chosen.packageName)
                Toast.makeText(
                    this,
                    "Mapped ${RemoteButtonService.formatKeyName(keyCode)} → ${chosen.label}",
                    Toast.LENGTH_SHORT,
                ).show()
                showRemapButtonsDialog()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showManageHomeAppsDialog() {
        val launchable = getAllLaunchableApps()
        val pinned = getPinnedPackages().toMutableSet()
        val labels = launchable.map { it.label }.toTypedArray()
        val checked = launchable.map { it.packageName in pinned }.toBooleanArray()

        AlertDialog.Builder(this)
            .setTitle("Home Screen Apps")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                val existingOrder = getPinnedPackages()
                val selectedSet = launchable
                    .filterIndexed { i, _ -> checked[i] }
                    .map { it.packageName }
                    .toSet()

                val updated = mutableListOf<String>()
                existingOrder.filterTo(updated) { it in selectedSet }
                launchable
                    .map { it.packageName }
                    .filterTo(updated) { it in selectedSet && it !in updated }

                savePinnedPackages(updated)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showWeatherLocationPrompt(isPrimary: Boolean) {
        val input = EditText(this).apply {
            hint = "City name or ZIP (e.g. San Marcos)"
            setSingleLine()
        }
        val title = if (isPrimary) "Primary Weather Location" else "Secondary Weather Location"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) {
                    searchWeatherCities(query, isPrimary)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun searchWeatherCities(query: String, isPrimary: Boolean) {
        executor.execute {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url =
                    "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=5&language=en&format=json"
                val json = JSONObject(WeatherUtils.fetchText(url))
                val results = json.optJSONArray("results")
                if (results == null || results.length() == 0) {
                    mainHandler.post {
                        Toast.makeText(this, "No locations found for '$query'", Toast.LENGTH_SHORT).show()
                    }
                    return@execute
                }

                val candidates = mutableListOf<Pair<String, WeatherLocation>>()
                for (i in 0 until results.length()) {
                    val item = results.getJSONObject(i)
                    val name = item.getString("name")
                    val admin1 = item.optString("admin1", "")
                    val country = item.optString("country_code", "")
                    val display = listOf(name, admin1, country)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    candidates.add(
                        display to WeatherLocation(
                            name = name,
                            lat = item.getDouble("latitude"),
                            lon = item.getDouble("longitude"),
                        ),
                    )
                }

                mainHandler.post {
                    AlertDialog.Builder(this)
                        .setTitle("Select Location")
                        .setItems(candidates.map { it.first }.toTypedArray()) { _, which ->
                            saveWeatherLocation(isPrimary, candidates[which].second)
                            refreshAllWeather()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            } catch (_: Exception) {
                mainHandler.post {
                    Toast.makeText(this, "Location search failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun getWeatherLocation(isPrimary: Boolean): WeatherLocation? {
        val prefix = if (isPrimary) "weather_primary" else "weather_secondary"
        val name = prefs.getString("${prefix}_name", null)
        if (name == null) {
            return if (isPrimary) {
                WeatherLocation(DEFAULT_CITY, SAN_MARCOS_LAT, SAN_MARCOS_LON)
            } else {
                null
            }
        }
        val lat = prefs.getFloat("${prefix}_lat", 0f).toDouble()
        val lon = prefs.getFloat("${prefix}_lon", 0f).toDouble()
        return WeatherLocation(name, lat, lon)
    }

    private fun saveWeatherLocation(isPrimary: Boolean, loc: WeatherLocation) {
        val prefix = if (isPrimary) "weather_primary" else "weather_secondary"
        prefs.edit()
            .putString("${prefix}_name", loc.name)
            .putFloat("${prefix}_lat", loc.lat.toFloat())
            .putFloat("${prefix}_lon", loc.lon.toFloat())
            .apply()
    }

    private fun clearWeatherLocation(isPrimary: Boolean) {
        val prefix = if (isPrimary) "weather_primary" else "weather_secondary"
        prefs.edit()
            .remove("${prefix}_name")
            .remove("${prefix}_lat")
            .remove("${prefix}_lon")
            .apply()
    }

    private fun buildPillButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.pill_bg)
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(16), dp(7), dp(16), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onClick() }
        }
    }

    private fun loadBackdropCatalogAndStart() {
        executor.execute {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                BACKDROP_DIR_NAME,
            )
            val extensions = setOf("jpg", "jpeg", "png", "webp")
            val files = dir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in extensions }
                ?.shuffled()
                ?: emptyList()

            mainHandler.post {
                backdropFiles = files
                backdropIndex = 0
                if (files.isNotEmpty()) {
                    mainHandler.removeCallbacks(slideshowRunnable)
                    mainHandler.post(slideshowRunnable)
                }
            }
        }
    }

    private fun advanceBackdrop() {
        if (backdropFiles.isEmpty()) return
        val file = backdropFiles[backdropIndex % backdropFiles.size]
        backdropIndex = (backdropIndex + 1) % backdropFiles.size

        executor.execute {
            val bitmap = decodeScaledBitmap(file, 1920, 1080) ?: return@execute
            mainHandler.post {
                val incoming = if (activeBackdropIsA) backdropB else backdropA
                val outgoing = if (activeBackdropIsA) backdropA else backdropB
                incoming.setImageBitmap(bitmap)
                incoming.animate().alpha(1f).setDuration(CROSSFADE_MS).start()
                outgoing.animate().alpha(0f).setDuration(CROSSFADE_MS).start()
                activeBackdropIsA = !activeBackdropIsA
            }
        }
    }

    private fun decodeScaledBitmap(file: File, maxW: Int, maxH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxW * 2 ||
                bounds.outHeight / sampleSize > maxH * 2
            ) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sampleSize)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun openAgendaDetail() {
        startActivity(Intent(this, AgendaDetailActivity::class.java))
    }

    private fun openWeatherDetail(isPrimary: Boolean) {
        val loc = getWeatherLocation(isPrimary) ?: return
        val intent = Intent(this, WeatherDetailActivity::class.java).apply {
            putExtra(WeatherDetailActivity.EXTRA_CITY_NAME, loc.name)
            putExtra(WeatherDetailActivity.EXTRA_LAT, loc.lat)
            putExtra(WeatherDetailActivity.EXTRA_LON, loc.lon)
        }
        startActivity(intent)
    }

    private fun refreshAllWeather() {
        val primary = getWeatherLocation(isPrimary = true) ?: return
        fetchWeatherForLocation(primary, primaryWeatherLine1, primaryWeatherLine2)

        val secondary = getWeatherLocation(isPrimary = false)
        if (secondary == null) {
            secondaryWeatherBox.visibility = View.GONE
        } else {
            secondaryWeatherBox.visibility = View.VISIBLE
            fetchWeatherForLocation(secondary, secondaryWeatherLine1, secondaryWeatherLine2)
        }
    }

    private fun fetchWeatherForLocation(
        loc: WeatherLocation,
        line1View: TextView,
        line2View: TextView,
    ) {
        executor.execute {
            try {
                val weatherUrl =
                    "https://api.open-meteo.com/v1/forecast?latitude=${loc.lat}&longitude=${loc.lon}" +
                        "&current=temperature_2m,weather_code&temperature_unit=fahrenheit"
                val weatherJson = JSONObject(WeatherUtils.fetchText(weatherUrl))
                val current = weatherJson.getJSONObject("current")
                val tempF = current.getDouble("temperature_2m").roundToInt()
                val code = current.getInt("weather_code")
                val (icon, desc) = WeatherUtils.describeWmoCode(code)

                mainHandler.post {
                    line1View.text = "$icon ${tempF}°F · $desc"
                    line2View.text = loc.name
                }
            } catch (_: Exception) {
                mainHandler.post {
                    line1View.text = "Weather N/A"
                    line2View.text = loc.name
                }
            }
        }
    }

    private fun loadAppArtwork(packageName: String): Drawable? {
        return try {
            packageManager.getApplicationBanner(packageName)
                ?: packageManager.getApplicationIcon(packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun launchApp(packageName: String, label: String) {
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "$label is not installed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getAllLaunchableApps(): List<TvApp> {
        return packageManager.getInstalledApplications(0)
            .filter { appInfo ->
                appInfo.packageName != packageName &&
                    (packageManager.getLeanbackLaunchIntentForPackage(appInfo.packageName) != null ||
                        packageManager.getLaunchIntentForPackage(appInfo.packageName) != null)
            }
            .map { appInfo ->
                TvApp(
                    label = packageManager.getApplicationLabel(appInfo).toString(),
                    packageName = appInfo.packageName,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun showAllAppsDialog() {
        val launchable = getAllLaunchableApps()
        val labels = launchable.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Installed Apps")
            .setItems(labels) { _, which ->
                val chosen = launchable[which]
                launchApp(chosen.packageName, chosen.label)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }

    companion object {
        private const val PREFS_NAME = "mytv_prefs"
        private const val KEY_PINNED_PACKAGES = "pinned_packages"
        private const val GRID_COLUMNS = 5
        private const val BACKDROP_DIR_NAME = "MyTVBackdrops"
        private const val SLIDESHOW_INTERVAL_MS = 30 * 60 * 1000L
        private const val WEATHER_REFRESH_MS = 15 * 60 * 1000L
        private const val CROSSFADE_MS = 1200L
        private const val SAN_MARCOS_LAT = 33.1434
        private const val SAN_MARCOS_LON = -117.1661
        private const val DEFAULT_CITY = "San Marcos"
    }
}
