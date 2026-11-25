package com.eli.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WeatherLogicTest {

    @Test
    fun parseOpenMeteoForecast_extractsCurrentHourlyDaily() {
        val sample = """
            {
              "current": {
                "temperature_2m": 19.4,
                "apparent_temperature": 18.8,
                "relative_humidity_2m": 62,
                "wind_speed_10m": 14.2,
                "weather_code": 2
              },
              "hourly": {
                "time": ["2026-11-25T14:00", "2026-11-25T15:00"],
                "temperature_2m": [19.4, 20.1],
                "weather_code": [2, 1]
              },
              "daily": {
                "time": ["2026-11-25"],
                "temperature_2m_max": [21.0],
                "temperature_2m_min": [13.2],
                "weather_code": [2]
              }
            }
        """.trimIndent()
        val parsed = WeatherParser.parseOpenMeteoForecast("Auckland", sample)
        assertNotNull(parsed)
        assertEquals("Auckland", parsed!!.cityName)
        assertEquals("19°C", WeatherParser.formatTemp(parsed.currentTempC))
        assertEquals("Partly cloudy", WeatherParser.wmoLabel(parsed.weatherCode))
        assertEquals(2, parsed.hourly.size)
        assertEquals("14:00", parsed.hourly.first().hourLabel)
        assertEquals(1, parsed.daily.size)
    }
}
