package com.defaria.mytv

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class WeatherDetailActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var cityTitleView: TextView
    private lateinit var heroTempView: TextView
    private lateinit var heroDescView: TextView
    private lateinit var heroMetaView: TextView
    private lateinit var hourlyRow: LinearLayout
    private lateinit var dailyColumn: LinearLayout
    private lateinit var backBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cityName = intent.getStringExtra(EXTRA_CITY_NAME) ?: "Weather"
        val lat = intent.getDoubleExtra(EXTRA_LAT, 33.1434)
        val lon = intent.getDoubleExtra(EXTRA_LON, -117.1661)

        setContentView(buildRootView(cityName))
        backBtn.requestFocus()
        loadDetailedForecast(lat, lon)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun buildRootView(cityName: String): View {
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

        cityTitleView = TextView(this).apply {
            text = "$cityName Forecast"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }

        backBtn = TextView(this).apply {
            text = "Back"
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.pill_bg)
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(20), dp(8), dp(20), dp(8))
            setOnClickListener { finish() }
        }

        topBar.addView(cityTitleView)
        topBar.addView(backBtn)
        root.addView(topBar)

        // Hero current conditions card
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = panelDrawable("#AA111827", "#3B4A62")
            setPadding(dp(24), dp(18), dp(24), dp(18))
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
        heroTempView = TextView(this).apply {
            text = "Loading..."
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f)
            typeface = Typeface.create("sans-serif-light", Typeface.BOLD)
        }
        heroDescView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        heroLeft.addView(heroTempView)
        heroLeft.addView(heroDescView)

        heroMetaView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.END
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        heroCard.addView(heroLeft)
        heroCard.addView(heroMetaView)
        root.addView(heroCard)

        // Hourly section
        root.addView(sectionHeader("Hourly Forecast (Next 24 Hours)"))

        val hourlyScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }
        hourlyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        hourlyScroll.addView(hourlyRow)
        root.addView(hourlyScroll)

        // 7-day section
        root.addView(sectionHeader("7-Day Forecast"))

        dailyColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }
        root.addView(dailyColumn)

        scroll.addView(root)
        return scroll
    }

    private fun sectionHeader(title: String): TextView {
        return TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(20)
            }
        }
    }

    private fun loadDetailedForecast(lat: Double, lon: Double) {
        executor.execute {
            try {
                val url =
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                        "&hourly=temperature_2m,precipitation_probability,weather_code" +
                        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                        "&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=auto&forecast_days=7"
                val json = JSONObject(WeatherUtils.fetchText(url))

                mainHandler.post {
                    renderForecast(json)
                }
            } catch (_: Exception) {
                mainHandler.post {
                    heroTempView.text = "Forecast Unavailable"
                    heroDescView.text = "Check network connection"
                }
            }
        }
    }

    private fun renderForecast(json: JSONObject) {
        val current = json.getJSONObject("current")
        val temp = current.getDouble("temperature_2m").roundToInt()
        val feels = current.getDouble("apparent_temperature").roundToInt()
        val humidity = current.getInt("relative_humidity_2m")
        val wind = current.getDouble("wind_speed_10m").roundToInt()
        val (curIcon, curDesc) = WeatherUtils.describeWmoCode(current.getInt("weather_code"))

        val daily = json.getJSONObject("daily")
        val dailyPrecip = daily.getJSONArray("precipitation_probability_max")
        val todayRainChance = dailyPrecip.optInt(0, 0)

        heroTempView.text = "$curIcon ${temp}°F"
        heroDescView.text = curDesc
        heroMetaView.text =
            "Feels like ${feels}°F  •  Rain chance $todayRainChance%\n" +
                "Humidity $humidity%  •  Wind $wind mph"

        // Hourly (find current hour index and show next 24h)
        hourlyRow.removeAllViews()
        val hourly = json.getJSONObject("hourly")
        val hTimes = hourly.getJSONArray("time")
        val hTemps = hourly.getJSONArray("temperature_2m")
        val hPrecip = hourly.getJSONArray("precipitation_probability")
        val hCodes = hourly.getJSONArray("weather_code")

        val curTimeStr = current.optString("time", "")
        val curHourPrefix = if (curTimeStr.length >= 13) curTimeStr.substring(0, 13) else ""
        var startIdx = 0
        for (i in 0 until hTimes.length()) {
            if (hTimes.getString(i).startsWith(curHourPrefix)) {
                startIdx = i
                break
            }
        }

        val endIdx = minOf(hTimes.length(), startIdx + 24)
        val inHourFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
        val outHourFmt = SimpleDateFormat("h a", Locale.US)

        for (i in startIdx until endIdx) {
            val rawTime = hTimes.getString(i)
            val label = if (i == startIdx) {
                "Now"
            } else {
                try {
                    outHourFmt.format(inHourFmt.parse(rawTime)!!)
                } catch (_: Exception) {
                    rawTime.takeLast(5)
                }
            }
            val hTemp = hTemps.getDouble(i).roundToInt()
            val hRain = hPrecip.optInt(i, 0)
            val (hIcon, _) = WeatherUtils.describeWmoCode(hCodes.getInt(i))
            hourlyRow.addView(buildHourlyCard(label, hIcon, "${hTemp}°", "💧 $hRain%"))
        }

        // 7-day forecast
        dailyColumn.removeAllViews()
        val dTimes = daily.getJSONArray("time")
        val dCodes = daily.getJSONArray("weather_code")
        val dMax = daily.getJSONArray("temperature_2m_max")
        val dMin = daily.getJSONArray("temperature_2m_min")

        val inDayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outDayFmt = SimpleDateFormat("EEE, MMM d", Locale.US)

        for (i in 0 until dTimes.length()) {
            val rawDate = dTimes.getString(i)
            val dayLabel = if (i == 0) {
                "Today"
            } else {
                try {
                    outDayFmt.format(inDayFmt.parse(rawDate)!!)
                } catch (_: Exception) {
                    rawDate
                }
            }
            val (dIcon, dDesc) = WeatherUtils.describeWmoCode(dCodes.getInt(i))
            val hi = dMax.getDouble(i).roundToInt()
            val lo = dMin.getDouble(i).roundToInt()
            val rain = dailyPrecip.optInt(i, 0)

            dailyColumn.addView(buildDailyRow(dayLabel, "$dIcon  $dDesc", "💧 $rain%", "${hi}° / ${lo}°"))
        }
    }

    private fun buildHourlyCard(time: String, icon: String, temp: String, rain: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(10)
            }

            addView(TextView(context).apply {
                text = time
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = icon
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(4))
            })
            addView(TextView(context).apply {
                text = temp
                setTextColor(Color.parseColor("#F8FAFC"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = rain
                setTextColor(Color.parseColor("#60A5FA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            })
        }
    }

    private fun buildDailyRow(day: String, cond: String, rain: String, hiLo: String): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(18), dp(11), dp(18), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(8)
            }

            addView(TextView(context).apply {
                text = day
                setTextColor(Color.parseColor("#F8FAFC"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            })
            addView(TextView(context).apply {
                text = cond
                setTextColor(Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.6f)
            })
            addView(TextView(context).apply {
                text = rain
                setTextColor(Color.parseColor("#60A5FA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f)
            })
            addView(TextView(context).apply {
                text = hiLo
                setTextColor(Color.parseColor("#F8FAFC"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f)
            })
        }
    }

    private fun panelDrawable(fillHex: String, strokeHex: String): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
            cornerRadius = dp(14).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }

    companion object {
        const val EXTRA_CITY_NAME = "city_name"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
    }
}
