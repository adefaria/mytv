package com.defaria.mytv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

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

    private var firstCard: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildRootView())
    }

    override fun onResume() {
        super.onResume()
        firstCard?.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Prevent Back from exiting when used as Home screen.
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun buildRootView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_gradient)
            setPadding(dp(48), dp(36), dp(48), dp(32))
        }

        root.addView(buildHeader())

        val spacerTop = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        root.addView(spacerTop)

        root.addView(buildCuratedRow())

        val spacerBottom = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        root.addView(spacerBottom)

        root.addView(buildFooter())
        return root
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val timeClock = TextClock(this).apply {
            format12Hour = "h:mm a"
            format24Hour = "HH:mm"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val dateClock = TextClock(this).apply {
            format12Hour = "EEE, MMM d"
            format24Hour = "EEE, MMM d"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }

        clockBox.addView(timeClock)
        clockBox.addView(dateClock)

        header.addView(title)
        header.addView(clockBox)
        return header
    }

    private fun buildCuratedRow(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(8), dp(16), dp(8), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        curatedApps.forEachIndexed { index, app ->
            val card = buildAppCard(app)
            if (index == 0) {
                firstCard = card
            }
            row.addView(card)
        }

        scroll.addView(row)
        return scroll
    }

    private fun buildAppCard(app: TvApp): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(16), dp(16), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(dp(180), dp(148)).apply {
                marginEnd = dp(20)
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
            layoutParams = LinearLayout.LayoutParams(dp(132), dp(76))
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (artwork != null) {
                setImageDrawable(artwork)
            }
        }

        val labelView = TextView(this).apply {
            text = app.label
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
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

        val allAppsBtn = buildPillButton("All Apps") {
            showAllAppsDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
        }

        val settingsBtn = buildPillButton("Settings") {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }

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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onClick() }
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
}
