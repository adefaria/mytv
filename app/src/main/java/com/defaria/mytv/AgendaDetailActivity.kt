package com.defaria.mytv

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class AgendaDetailActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences

    private lateinit var heroCountView: TextView
    private lateinit var heroSubView: TextView
    private lateinit var heroMetaView: TextView
    private lateinit var calendarColumn: LinearLayout
    private lateinit var todoColumn: LinearLayout
    private lateinit var backBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("mytv_prefs", MODE_PRIVATE)
        setContentView(buildRootView())
        backBtn.requestFocus()
        loadAgenda()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun buildRootView(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundResource(R.drawable.bg_gradient)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(44), dp(28), dp(44), dp(28))
        }

        // Top bar
        val topBar = LinearLayout(this).apply {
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
        val titleView = TextView(this).apply {
            text = "Today's Agenda"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val dateSubtitle = TextView(this).apply {
            text = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date())
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        titleBox.addView(titleView)
        titleBox.addView(dateSubtitle)

        val settingsBtn = pillButton("Settings") {
            HomeAssistantClient.showConfigDialog(this, prefs) { loadAgenda() }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10)
        }

        val refreshBtn = pillButton("Refresh") {
            loadAgenda()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10)
        }

        backBtn = pillButton("Back") { finish() }

        topBar.addView(titleBox)
        topBar.addView(settingsBtn)
        topBar.addView(refreshBtn)
        topBar.addView(backBtn)
        root.addView(topBar)

        // Hero summary card
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = panelDrawable("#AA111827", "#3B4A62")
            setPadding(dp(24), dp(16), dp(24), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(18)
            }
        }

        val heroLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        heroCountView = TextView(this).apply {
            text = "Loading..."
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        heroSubView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        heroLeft.addView(heroCountView)
        heroLeft.addView(heroSubView)

        heroMetaView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.END
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        heroCard.addView(heroLeft)
        heroCard.addView(heroMetaView)
        root.addView(heroCard)

        // Two-column layout: Calendar (left) + To-Do (right)
        val columnsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(20)
            }
        }

        val leftContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                marginEnd = dp(12)
            }
        }
        leftContainer.addView(sectionHeader("Calendar Events"))
        calendarColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }
        leftContainer.addView(calendarColumn)

        val rightContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                marginStart = dp(12)
            }
        }
        rightContainer.addView(sectionHeader("To-Do Due Today"))
        todoColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }
        rightContainer.addView(todoColumn)

        columnsRow.addView(leftContainer)
        columnsRow.addView(rightContainer)
        root.addView(columnsRow)

        scroll.addView(root)
        return scroll
    }

    private fun loadAgenda() {
        val baseUrl = HomeAssistantClient.getBaseUrl(prefs)
        val token = HomeAssistantClient.getToken(prefs)

        if (token.isEmpty()) {
            showSetupRequired(baseUrl)
            return
        }

        heroCountView.text = "Loading..."
        heroSubView.text = "Fetching today's schedule from Home Assistant"
        heroMetaView.text = baseUrl
        calendarColumn.removeAllViews()
        todoColumn.removeAllViews()

        executor.execute {
            try {
                val data = HomeAssistantClient.fetchTodayAgenda(baseUrl, token)
                val updatedAt = SimpleDateFormat("h:mm a", Locale.US).format(Date())
                mainHandler.post {
                    renderAgenda(data, updatedAt)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    renderError(baseUrl, e.message ?: "Unable to connect to Home Assistant")
                }
            }
        }
    }

    private fun showSetupRequired(baseUrl: String) {
        heroCountView.text = "Home Assistant Setup Required"
        heroSubView.text = "Add your Home Assistant Long-Lived Access Token to load today's events and tasks."
        heroMetaView.text = "Server: $baseUrl"

        calendarColumn.removeAllViews()
        todoColumn.removeAllViews()

        val setupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelDrawable("#AA1E293B", "#3B4A62")
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        val msg = TextView(this).apply {
            text = "Open Settings above (or Customize → Home Assistant Settings) to enter your token."
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        val btn = pillButton("Configure Home Assistant") {
            HomeAssistantClient.showConfigDialog(this, prefs) { loadAgenda() }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12)
        }
        setupCard.addView(msg)
        setupCard.addView(btn)
        calendarColumn.addView(setupCard)

        todoColumn.addView(emptyCard("Waiting for Home Assistant configuration"))
    }

    private fun renderError(baseUrl: String, message: String) {
        heroCountView.text = "Connection Error"
        heroSubView.text = message
        heroMetaView.text = baseUrl
        calendarColumn.removeAllViews()
        todoColumn.removeAllViews()
        calendarColumn.addView(emptyCard("Could not load calendar events"))
        todoColumn.addView(emptyCard("Could not load to-do items"))
    }

    private fun renderAgenda(
        data: HomeAssistantClient.AgendaData,
        updatedAt: String,
    ) {
        val evLabel = if (data.events.size == 1) "1 Event" else "${data.events.size} Events"
        val todoLabel = if (data.todos.size == 1) "1 Task Due" else "${data.todos.size} Tasks Due"
        heroCountView.text = "$evLabel  •  $todoLabel"
        heroSubView.text = "${data.calendarCount} calendar(s) • ${data.todoListCount} to-do list(s)"
        heroMetaView.text = "Home Assistant\nUpdated $updatedAt"

        calendarColumn.removeAllViews()
        if (data.events.isEmpty()) {
            calendarColumn.addView(emptyCard("No calendar events scheduled for today"))
        } else {
            data.events.forEach { ev ->
                calendarColumn.addView(buildEventCard(ev, showCalendarName = data.calendarCount > 1))
            }
        }

        todoColumn.removeAllViews()
        if (data.todos.isEmpty()) {
            todoColumn.addView(emptyCard("No to-do items due today"))
        } else {
            data.todos.forEach { item ->
                todoColumn.addView(buildTodoCard(item, showListName = data.todoListCount > 1))
            }
        }
    }

    private fun buildEventCard(
        ev: HomeAssistantClient.CalendarEvent,
        showCalendarName: Boolean,
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.weather_box_bg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val timeView = TextView(this).apply {
            text = ev.timeLabel
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val titleView = TextView(this).apply {
            text = ev.summary
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        card.addView(timeView)
        card.addView(titleView)

        val metaParts = mutableListOf<String>()
        if (showCalendarName) metaParts.add(ev.calendarName)
        if (ev.location.isNotEmpty()) metaParts.add(ev.location)
        if (metaParts.isNotEmpty()) {
            val metaView = TextView(this).apply {
                text = metaParts.joinToString(" • ")
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            card.addView(metaView)
        }

        return card
    }

    private fun buildTodoCard(
        item: HomeAssistantClient.TodoItem,
        showListName: Boolean,
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.weather_box_bg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val dueView = TextView(this).apply {
            text = item.dueLabel
            setTextColor(Color.parseColor("#FCD34D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val titleView = TextView(this).apply {
            text = "☐  ${item.summary}"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        card.addView(dueView)
        card.addView(titleView)

        val metaParts = mutableListOf<String>()
        if (showListName) metaParts.add(item.listName)
        if (item.description.isNotEmpty()) metaParts.add(item.description)
        if (metaParts.isNotEmpty()) {
            val metaView = TextView(this).apply {
                text = metaParts.joinToString(" • ")
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 2
            }
            card.addView(metaView)
        }

        return card
    }

    private fun emptyCard(message: String): View {
        return TextView(this).apply {
            text = message
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = panelDrawable("#881E293B", "#2D3B4E")
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    private fun pillButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.pill_bg)
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(20), dp(8), dp(20), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onClick() }
        }
    }

    private fun sectionHeader(title: String): TextView {
        return TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
    }

    private fun panelDrawable(fillHex: String, strokeHex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }
}
