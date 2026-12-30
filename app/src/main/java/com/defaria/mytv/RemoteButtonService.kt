package com.defaria.mytv

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import org.json.JSONObject

class RemoteButtonService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastHomeRedirectMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in AMAZON_LAUNCHER_PACKAGES) {
            launchMyTv()
        }
    }

    override fun onInterrupt() {
        // Nothing to clean up.
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val capture = captureListener
        if (capture != null) {
            if (code in ignoredCaptureKeys) {
                return super.onKeyEvent(event)
            }
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                captureListener = null
                mainHandler.post { capture(code) }
            }
            return true
        }

        if (code == KeyEvent.KEYCODE_HOME) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                launchMyTv()
            }
            return true
        }

        val targetPkg = getMappings(this)[code] ?: return super.onKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            launchPackage(targetPkg)
        }
        return true
    }

    private fun launchMyTv() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHomeRedirectMs < HOME_REDIRECT_DEBOUNCE_MS) return
        lastHomeRedirectMs = now
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(intent)
    }

    private fun launchPackage(packageName: String) {
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
    }

    companion object {
        private const val PREFS_NAME = "mytv_prefs"
        private const val KEY_BUTTON_MAPPINGS = "button_mappings"
        private const val HOME_REDIRECT_DEBOUNCE_MS = 400L

        private val AMAZON_LAUNCHER_PACKAGES = setOf(
            "com.amazon.tv.launcher",
            "com.amazon.firehomestarter",
        )

        @Volatile
        var captureListener: ((Int) -> Unit)? = null

        private val ignoredCaptureKeys = setOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
        )

        fun getMappings(context: Context): Map<Int, String> {
            val prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val raw = prefs.getString(KEY_BUTTON_MAPPINGS, null) ?: return emptyMap()
            return try {
                val json = JSONObject(raw)
                val map = mutableMapOf<Int, String>()
                json.keys().forEach { key ->
                    val keyCode = key.toIntOrNull()
                    if (keyCode != null) {
                        map[keyCode] = json.getString(key)
                    }
                }
                map
            } catch (_: Exception) {
                emptyMap()
            }
        }

        fun setMapping(context: Context, keyCode: Int, packageName: String) {
            val updated = getMappings(context).toMutableMap()
            updated[keyCode] = packageName
            saveMappings(context, updated)
        }

        fun removeMapping(context: Context, keyCode: Int) {
            val updated = getMappings(context).toMutableMap()
            updated.remove(keyCode)
            saveMappings(context, updated)
        }

        private fun saveMappings(context: Context, map: Map<Int, String>) {
            val json = JSONObject()
            map.forEach { (k, v) -> json.put(k.toString(), v) }
            context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_BUTTON_MAPPINGS, json.toString())
                .apply()
        }

        fun formatKeyName(keyCode: Int): String {
            val raw = KeyEvent.keyCodeToString(keyCode)
                .removePrefix("KEYCODE_")
                .replace('_', ' ')
            return "$raw (#$keyCode)"
        }

        fun isServiceEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            val expected = ComponentName(context, RemoteButtonService::class.java)
            return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val si = info.resolveInfo?.serviceInfo ?: return@any false
                    ComponentName(si.packageName, si.name) == expected
                }
        }
    }
}
