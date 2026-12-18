package com.defaria.mytv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private data class TvApp(
        val label: String,
        val packageName: String,
    )

    private val curatedApps = listOf(
        TvApp("YouTube", "com.google.android.youtube.tv"),
        TvApp("Jellyfin", "org.jellyfin.androidtv"),
        TvApp("Jellywatch", "com.jellywatch.tv"),
        TvApp("Plex", "com.plexapp.android"),
        TvApp("Prime Video", "com.amazon.amazonvideo.livingroom"),
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var firstCard: View? = null
    private lateinit var weatherPrimaryView: TextView
    private lateinit var weatherSecondaryView: TextView
    private lateinit var backdropA: ImageView
    private lateinit var backdropB: ImageView
    private var activeBackdropIsA = false

    private var backdropFiles: List<File> = emptyList()
    private var backdropIndex = 0

    private val weatherRefreshRunnable = object : Runnable {
        override fun run() {
            refreshWeather()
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
        setContentView(buildRootView())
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

        content.addView(buildAppGrid(curatedApps, columns = 5))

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

        val title = TextView(this).apply {
            text = "MyTV"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }

        val weatherBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(28)
            }
        }

        weatherPrimaryView = TextView(this).apply {
            text = "Weather..."
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        weatherSecondaryView = TextView(this).apply {
            text = "Locating..."
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }

        weatherBox.addView(weatherPrimaryView)
        weatherBox.addView(weatherSecondaryView)

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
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

        header.addView(title)
        header.addView(weatherBox)
        header.addView(clockBox)
        return header
    }

    private fun buildAppGrid(apps: List<TvApp>, columns: Int): View {
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val rows = apps.chunked(columns)
        rows.forEachIndexed { rowIndex, rowApps ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (rowIndex > 0) topMargin = dp(14)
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

            grid.addView(rowLayout)
        }

        return grid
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

    private fun buildFooter(): View {
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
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

        footer.addView(nextPhotoBtn)
        footer.addView(allAppsBtn)
        footer.addView(settingsBtn)
        return footer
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

    private fun refreshWeather() {
        executor.execute {
            try {
                val geoJson = JSONObject(fetchText("https://ipwho.is/"))
                if (!geoJson.optBoolean("success", false)) {
                    throw IllegalStateException("Geolocation lookup failed")
                }
                val lat = geoJson.getDouble("latitude")
                val lon = geoJson.getDouble("longitude")
                val city = geoJson.optString("city", "Local")

                val weatherUrl =
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,weather_code&temperature_unit=fahrenheit"
                val weatherJson = JSONObject(fetchText(weatherUrl))
                val current = weatherJson.getJSONObject("current")
                val tempF = current.getDouble("temperature_2m").roundToInt()
                val code = current.getInt("weather_code")
                val (icon, desc) = describeWmoCode(code)

                mainHandler.post {
                    weatherPrimaryView.text = "$icon ${tempF}°F · $desc"
                    weatherSecondaryView.text = city
                }
            } catch (_: Exception) {
                mainHandler.post {
                    weatherPrimaryView.text = "Weather N/A"
                    weatherSecondaryView.text = "Offline"
                }
            }
        }
    }

    private fun fetchText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            requestMethod = "GET"
        }
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun describeWmoCode(code: Int): Pair<String, String> {
        return when (code) {
            0 -> "☀️" to "Clear"
            1, 2 -> "⛅" to "Partly Cloudy"
            3 -> "☁️" to "Overcast"
            45, 48 -> "🌫️" to "Fog"
            51, 53, 55, 56, 57 -> "🌦️" to "Drizzle"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️" to "Rain"
            71, 73, 75, 77, 85, 86 -> "❄️" to "Snow"
            95, 96, 99 -> "⛈️" to "Storm"
            else -> "🌡️" to "Fair"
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

    private fun showAllAppsDialog() {
        val launchable = packageManager.getInstalledApplications(0)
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
        private const val BACKDROP_DIR_NAME = "MyTVBackdrops"
        private const val SLIDESHOW_INTERVAL_MS = 30 * 60 * 1000L
        private const val WEATHER_REFRESH_MS = 15 * 60 * 1000L
        private const val CROSSFADE_MS = 1200L
    }
}
