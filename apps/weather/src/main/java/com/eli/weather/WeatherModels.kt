package com.eli.weather

import org.json.JSONObject
import kotlin.math.roundToInt

data class HourlyPoint(
    val hourLabel: String,
    val tempC: Double,
    val weatherCode: Int
)

data class DailyPoint(
    val dateLabel: String,
    val minC: Double,
    val maxC: Double,
    val weatherCode: Int
)

data class WeatherForecast(
    val cityName: String,
    val currentTempC: Double,
    val apparentTempC: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val weatherCode: Int,
    val isDay: Boolean = true,
    val hourly: List<HourlyPoint>,
    val daily: List<DailyPoint>
)

data class CityOption(
    val name: String,
    val country: String,
    val latitude: Double,
    val longitude: Double
)

object WeatherParser {

    fun wmoLabel(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Cloudy"
    }

    fun parseOpenMeteoForecast(cityName: String, jsonText: String): WeatherForecast? {
        return runCatching {
            val root = JSONObject(jsonText)
            val current = root.getJSONObject("current")
            val hourlyObj = root.getJSONObject("hourly")
            val hTimes = hourlyObj.getJSONArray("time")
            val hTemps = hourlyObj.getJSONArray("temperature_2m")
            val hCodes = hourlyObj.getJSONArray("weather_code")
            val currentTime = current.optString("time", "")
            val currentHour = currentTime.substringBefore(':')
            val startIndex = (0 until hTimes.length())
                .firstOrNull { hTimes.getString(it) >= "$currentHour:00" } ?: 0
            val hourlyList = buildList {
                val end = minOf(hTimes.length(), hTemps.length(), hCodes.length(), startIndex + 24)
                for (i in startIndex until end) {
                    val rawTime = hTimes.getString(i)
                    val hhmm = rawTime.substringAfter('T', rawTime).take(5)
                    add(HourlyPoint(hhmm, hTemps.getDouble(i), hCodes.getInt(i)))
                }
            }
            val dailyObj = root.getJSONObject("daily")
            val dTimes = dailyObj.getJSONArray("time")
            val dMax = dailyObj.getJSONArray("temperature_2m_max")
            val dMin = dailyObj.getJSONArray("temperature_2m_min")
            val dCodes = dailyObj.getJSONArray("weather_code")
            val dailyList = buildList {
                val count = minOf(7, dTimes.length(), dMax.length(), dMin.length(), dCodes.length())
                val todayIso = currentTime.substringBefore('T').ifEmpty { java.time.LocalDate.now().toString() }
                for (i in 0 until count) {
                    if (dTimes.getString(i) < todayIso) continue
                    add(
                        DailyPoint(
                            dateLabel = dTimes.getString(i),
                            minC = dMin.getDouble(i),
                            maxC = dMax.getDouble(i),
                            weatherCode = dCodes.getInt(i)
                        )
                    )
                }
            }
            WeatherForecast(
                cityName = cityName,
                currentTempC = current.getDouble("temperature_2m"),
                apparentTempC = current.optDouble("apparent_temperature", current.getDouble("temperature_2m")),
                humidityPercent = current.optInt("relative_humidity_2m", 0),
                windKmh = current.optDouble("wind_speed_10m", 0.0),
                weatherCode = current.optInt("weather_code", 0),
                isDay = current.optInt("is_day", 1) == 1,
                hourly = hourlyList,
                daily = dailyList
            )
        }.getOrNull()
    }

    fun formatTemp(tempC: Double): String = "${tempC.roundToInt()}°C"
}
