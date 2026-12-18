package com.defaria.mytv

import java.net.HttpURLConnection
import java.net.URL

object WeatherUtils {

    fun fetchText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            requestMethod = "GET"
        }
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun describeWmoCode(code: Int): Pair<String, String> {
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
}
