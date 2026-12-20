package com.defaria.mytv

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import android.util.TypedValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object HomeAssistantClient {

    const val DEFAULT_BASE_URL = "http://192.168.86.31:8123"
    private const val KEY_HA_URL = "ha_base_url"
    private const val KEY_HA_TOKEN = "ha_token"

    data class CalendarEvent(
        val summary: String,
        val timeLabel: String,
        val sortKey: String,
        val calendarName: String,
        val location: String,
        val isAllDay: Boolean,
    )

    data class TodoItem(
        val summary: String,
        val dueLabel: String,
        val sortKey: String,
        val listName: String,
        val description: String,
    )

    data class AgendaData(
        val events: List<CalendarEvent>,
        val todos: List<TodoItem>,
        val calendarCount: Int,
        val todoListCount: Int,
    )

    fun getBaseUrl(prefs: SharedPreferences): String {
        val raw = prefs.getString(KEY_HA_URL, DEFAULT_BASE_URL)?.trim().orEmpty()
        val normalized = if (raw.isEmpty()) DEFAULT_BASE_URL else raw
        return normalized.trimEnd('/')
    }

    fun getToken(prefs: SharedPreferences): String {
        return prefs.getString(KEY_HA_TOKEN, "")?.trim().orEmpty()
    }

    fun saveConfig(prefs: SharedPreferences, baseUrl: String, token: String) {
        val cleanUrl = baseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }
        prefs.edit()
            .putString(KEY_HA_URL, cleanUrl)
            .putString(KEY_HA_TOKEN, token.trim())
            .apply()
    }

    fun showConfigDialog(
        context: Context,
        prefs: SharedPreferences,
        onSaved: (() -> Unit)? = null,
    ) {
        val pad = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            16f,
            context.resources.displayMetrics,
        ).toInt()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val urlLabel = TextView(context).apply {
            text = "Home Assistant URL"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        val urlInput = EditText(context).apply {
            hint = DEFAULT_BASE_URL
            setText(getBaseUrl(prefs))
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }

        val tokenLabel = TextView(context).apply {
            text = "Long-Lived Access Token"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, pad / 2, 0, 0)
        }
        val tokenInput = EditText(context).apply {
            hint = "Paste Home Assistant Bearer token"
            setText(getToken(prefs))
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        container.addView(urlLabel)
        container.addView(urlInput)
        container.addView(tokenLabel)
        container.addView(tokenInput)

        AlertDialog.Builder(context)
            .setTitle("Home Assistant Settings")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                saveConfig(prefs, urlInput.text.toString(), tokenInput.text.toString())
                onSaved?.invoke()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun fetchTodayAgenda(baseUrl: String, token: String): AgendaData {
        val statesJson = request(
            urlString = "$baseUrl/api/states",
            method = "GET",
            token = token,
            body = null,
        )
        val states = JSONArray(statesJson)
        val calendars = mutableListOf<Pair<String, String>>()
        val todoLists = mutableListOf<Pair<String, String>>()

        for (i in 0 until states.length()) {
            val stateObj = states.optJSONObject(i) ?: continue
            val entityId = stateObj.optString("entity_id")
            val attrs = stateObj.optJSONObject("attributes")
            val friendlyName = attrs?.optString("friendly_name")?.takeIf { it.isNotBlank() } ?: entityId
            when {
                entityId.startsWith("calendar.") -> calendars.add(entityId to friendlyName)
                entityId.startsWith("todo.") -> todoLists.add(entityId to friendlyName)
            }
        }

        val (todayStr, startIso, endIso) = todayIsoBounds()
        val events = mutableListOf<CalendarEvent>()
        for ((entityId, calName) in calendars) {
            val url = "$baseUrl/api/calendars/$entityId?start=${URLEncoder.encode(startIso, "UTF-8")}&end=${URLEncoder.encode(endIso, "UTF-8")}"
            val raw = request(urlString = url, method = "GET", token = token, body = null)
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val ev = arr.optJSONObject(i) ?: continue
                parseCalendarEvent(ev, calName)?.let { events.add(it) }
            }
        }

        val todos = mutableListOf<TodoItem>()
        for ((entityId, listName) in todoLists) {
            val payload = JSONObject().apply {
                put("entity_id", entityId)
                put("status", JSONArray().put("needs_action"))
            }.toString()
            val raw = request(
                urlString = "$baseUrl/api/services/todo/get_items?return_response",
                method = "POST",
                token = token,
                body = payload,
            )
            val root = JSONObject(raw)
            val items = root.optJSONObject("service_response")
                ?.optJSONObject(entityId)
                ?.optJSONArray("items")
                ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                parseTodoDueToday(item, listName, todayStr)?.let { todos.add(it) }
            }
        }

        val sortedEvents = events.sortedWith(
            compareByDescending<CalendarEvent> { it.isAllDay }.thenBy { it.sortKey },
        )
        val sortedTodos = todos.sortedWith(
            compareBy<TodoItem> { it.sortKey }.thenBy { it.summary.lowercase(Locale.US) },
        )

        return AgendaData(
            events = sortedEvents,
            todos = sortedTodos,
            calendarCount = calendars.size,
            todoListCount = todoLists.size,
        )
    }

    private fun parseCalendarEvent(ev: JSONObject, calendarName: String): CalendarEvent? {
        val summary = ev.optString("summary").trim().ifEmpty { "Untitled Event" }
        val location = ev.optString("location").trim()
        val startObj = ev.optJSONObject("start") ?: return null
        val endObj = ev.optJSONObject("end")

        val startDateTime = startObj.optString("dateTime").trim()
        val startDate = startObj.optString("date").trim()

        return if (startDateTime.isNotEmpty()) {
            val startParsed = parseIsoDateTime(startDateTime)
            val endDateTime = endObj?.optString("dateTime")?.trim().orEmpty()
            val endParsed = if (endDateTime.isNotEmpty()) parseIsoDateTime(endDateTime) else null

            val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
            val timeLabel = when {
                startParsed != null && endParsed != null ->
                    "${timeFmt.format(startParsed)} – ${timeFmt.format(endParsed)}"
                startParsed != null -> timeFmt.format(startParsed)
                else -> startDateTime
            }
            val sortKey = startParsed?.let {
                SimpleDateFormat("HH:mm:ss", Locale.US).format(it)
            } ?: startDateTime
            CalendarEvent(
                summary = summary,
                timeLabel = timeLabel,
                sortKey = sortKey,
                calendarName = calendarName,
                location = location,
                isAllDay = false,
            )
        } else if (startDate.isNotEmpty()) {
            CalendarEvent(
                summary = summary,
                timeLabel = "All Day",
                sortKey = "00:00:00",
                calendarName = calendarName,
                location = location,
                isAllDay = true,
            )
        } else {
            null
        }
    }

    private fun parseTodoDueToday(item: JSONObject, listName: String, todayStr: String): TodoItem? {
        val status = item.optString("status").trim()
        if (status == "completed") return null

        val due = item.optString("due").trim()
        if (due.length < 10 || due.substring(0, 10) != todayStr) return null

        val summary = item.optString("summary").trim().ifEmpty { "Untitled Task" }
        val description = item.optString("description").trim()
        val (dueLabel, sortKey) = if (due.contains("T")) {
            val parsed = parseIsoDateTime(due)
            if (parsed != null) {
                val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
                val sortFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                "Due ${timeFmt.format(parsed)}" to "1_${sortFmt.format(parsed)}"
            } else {
                "Due Today" to "0_00:00:00"
            }
        } else {
            "Due Today" to "0_00:00:00"
        }

        return TodoItem(
            summary = summary,
            dueLabel = dueLabel,
            sortKey = sortKey,
            listName = listName,
            description = description,
        )
    }

    private fun todayIsoBounds(): Triple<String, String, String> {
        val cal = Calendar.getInstance()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)

        val todayStr = dateFmt.format(cal.time)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startIso = isoFmt.format(cal.time)

        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        cal.set(Calendar.SECOND, 59)
        val endIso = isoFmt.format(cal.time)

        return Triple(todayStr, startIso, endIso)
    }

    private fun parseIsoDateTime(raw: String): Date? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
        )
        for (pattern in patterns) {
            try {
                return SimpleDateFormat(pattern, Locale.US).parse(raw)
            } catch (_: Exception) {
                // Try next ISO-8601 variant.
            }
        }
        return null
    }

    private fun request(
        urlString: String,
        method: String,
        token: String,
        body: String?,
    ): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = text.take(160).ifEmpty { conn.responseMessage ?: "Request failed" }
                throw IllegalStateException("HTTP $code: $detail")
            }
            text
        } finally {
            conn.disconnect()
        }
    }
}
