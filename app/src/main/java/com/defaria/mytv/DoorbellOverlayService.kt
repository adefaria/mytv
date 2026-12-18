package com.defaria.mytv

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

class DoorbellOverlayService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private var mqttThread: Thread? = null

    private var windowManager: WindowManager? = null
    private var currentOverlay: View? = null
    private var currentWebView: WebView? = null

    private val dismissRunnable = Runnable { hideOverlay() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startMqttLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_DOORBELL -> mainHandler.post { showDoorbellPip("Front Door") }
            ACTION_HIDE_OVERLAY -> mainHandler.post { hideOverlay() }
            ACTION_SHOW_MESSAGE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Notification"
                val body = intent.getStringExtra(EXTRA_BODY) ?: ""
                mainHandler.post { showMessageOverlay(title, body) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running.set(false)
        mqttThread?.interrupt()
        mainHandler.removeCallbacks(dismissRunnable)
        hideOverlay()
        super.onDestroy()
    }

    private fun startMqttLoop() {
        if (!running.compareAndSet(false, true)) return
        mqttThread = Thread {
            while (running.get()) {
                try {
                    runMqttSession()
                } catch (_: Exception) {
                    // Reconnect after brief backoff if broker is temporarily unreachable.
                }
                try {
                    Thread.sleep(5000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun runMqttSession() {
        val socket = Socket()
        socket.connect(InetSocketAddress(MQTT_HOST, MQTT_PORT), 5000)
        socket.soTimeout = 45000
        try {
            val out = DataOutputStream(socket.getOutputStream())
            val input = DataInputStream(socket.getInputStream())

            sendConnect(out, "mytv-${System.currentTimeMillis() % 100000}")
            // Expect CONNACK (packet type 2)
            val connackType = readPacket(input).first
            if (connackType != 2) return

            sendSubscribe(out, 1, TOPIC_RING_DING)
            readPacket(input) // SUBACK
            sendSubscribe(out, 2, TOPIC_MYTV_NOTIFY)
            readPacket(input) // SUBACK

            var lastPing = System.currentTimeMillis()
            while (running.get()) {
                if (System.currentTimeMillis() - lastPing > 25000) {
                    out.write(byteArrayOf(0xC0.toByte(), 0x00)) // PINGREQ
                    out.flush()
                    lastPing = System.currentTimeMillis()
                }
                if (socket.getInputStream().available() > 0) {
                    val (type, body) = readPacket(input)
                    if (type == 3) { // PUBLISH
                        handlePublish(body)
                    }
                } else {
                    Thread.sleep(250)
                }
            }
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun handlePublish(body: ByteArray) {
        if (body.size < 2) return
        val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
        if (2 + topicLen > body.size) return
        val topic = String(body, 2, topicLen, StandardCharsets.UTF_8)
        val payload = String(body, 2 + topicLen, body.size - 2 - topicLen, StandardCharsets.UTF_8).trim()

        if (topic.endsWith("/ding/state") && payload.equals("ON", ignoreCase = true)) {
            mainHandler.post { showDoorbellPip("Front Door") }
        } else if (topic == TOPIC_MYTV_NOTIFY && payload.isNotEmpty()) {
            try {
                val json = JSONObject(payload)
                val title = json.optString("title", "Notification")
                val msg = json.optString("message", payload)
                mainHandler.post { showMessageOverlay(title, msg) }
            } catch (_: Exception) {
                mainHandler.post { showMessageOverlay("Notification", payload) }
            }
        }
    }

    private fun showDoorbellPip(titleText: String) {
        if (!Settings.canDrawOverlays(this)) return
        hideOverlay()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0F172A"))
                setStroke(dp(2), Color.parseColor("#3B82F6"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        val header = TextView(this).apply {
            text = "🔔 $titleText"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), dp(6))
        }

        val webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            webViewClient = WebViewClient()
            loadUrl(GO2RTC_STREAM_URL)
            layoutParams = LinearLayout.LayoutParams(dp(340), dp(192))
        }
        currentWebView = webView

        container.addView(header)
        container.addView(webView)

        attachOverlay(container, Gravity.TOP or Gravity.END, dp(24), dp(24))
        mainHandler.postDelayed(dismissRunnable, DOORBELL_TIMEOUT_MS)
    }

    private fun showMessageOverlay(titleText: String, bodyText: String) {
        if (!Settings.canDrawOverlays(this)) return
        hideOverlay()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0F172A"))
                setStroke(dp(2), Color.parseColor("#60A5FA"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(dp(320), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val title = TextView(this).apply {
            text = "📢 $titleText"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val body = TextView(this).apply {
            text = bodyText
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, 0)
        }

        container.addView(title)
        if (bodyText.isNotBlank()) {
            container.addView(body)
        }

        attachOverlay(container, Gravity.TOP or Gravity.END, dp(24), dp(24))
        mainHandler.postDelayed(dismissRunnable, MESSAGE_TIMEOUT_MS)
    }

    private fun attachOverlay(view: View, gravity: Int, xMargin: Int, yMargin: Int) {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity
            x = xMargin
            y = yMargin
        }
        windowManager?.addView(view, params)
        currentOverlay = view
    }

    private fun hideOverlay() {
        mainHandler.removeCallbacks(dismissRunnable)
        currentWebView?.apply {
            loadUrl("about:blank")
            destroy()
        }
        currentWebView = null
        currentOverlay?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        currentOverlay = null
    }

    private fun sendConnect(out: DataOutputStream, clientId: String) {
        val payload = ByteArrayOutputStream()
        writeMqttString(payload, "MQTT")
        payload.write(4) // MQTT 3.1.1
        payload.write(0x02) // Clean session
        payload.write(0)
        payload.write(60) // Keepalive 60s
        writeMqttString(payload, clientId)

        val body = payload.toByteArray()
        out.write(0x10)
        writeRemainingLength(out, body.size)
        out.write(body)
        out.flush()
    }

    private fun sendSubscribe(out: DataOutputStream, packetId: Int, topic: String) {
        val payload = ByteArrayOutputStream()
        payload.write((packetId shr 8) and 0xFF)
        payload.write(packetId and 0xFF)
        writeMqttString(payload, topic)
        payload.write(0) // QoS 0

        val body = payload.toByteArray()
        out.write(0x82)
        writeRemainingLength(out, body.size)
        out.write(body)
        out.flush()
    }

    private fun readPacket(input: DataInputStream): Pair<Int, ByteArray> {
        val header = input.readUnsignedByte()
        val type = (header shr 4) and 0x0F
        var multiplier = 1
        var len = 0
        while (true) {
            val encoded = input.readUnsignedByte()
            len += (encoded and 0x7F) * multiplier
            if ((encoded and 0x80) == 0) break
            multiplier *= 128
        }
        val body = ByteArray(len)
        input.readFully(body)
        return type to body
    }

    private fun writeMqttString(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        out.write((bytes.size shr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeRemainingLength(out: DataOutputStream, length: Int) {
        var x = length
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }

    companion object {
        const val ACTION_SHOW_DOORBELL = "com.defaria.mytv.SHOW_DOORBELL"
        const val ACTION_HIDE_OVERLAY = "com.defaria.mytv.HIDE_OVERLAY"
        const val ACTION_SHOW_MESSAGE = "com.defaria.mytv.SHOW_MESSAGE"
        const val EXTRA_TITLE = "title"
        const val EXTRA_BODY = "body"

        private const val MQTT_HOST = "192.168.86.31"
        private const val MQTT_PORT = 1883
        private const val TOPIC_RING_DING = "ring/+/camera/+/ding/state"
        private const val TOPIC_MYTV_NOTIFY = "mytv/notify"
        private const val GO2RTC_STREAM_URL =
            "http://192.168.86.31:1984/stream.html?src=front_door&mode=mse,webrtc,mp4,mjpeg"
        private const val DOORBELL_TIMEOUT_MS = 25_000L
        private const val MESSAGE_TIMEOUT_MS = 10_000L
    }
}
