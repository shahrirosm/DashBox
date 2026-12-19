package app.shahrirosm.dashbox.feature.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DashboardEnginesTest {

    @Test
    fun `parses Open-Meteo current weather JSON cleanly`() {
        val json = """
            {
              "current": {
                "temperature_2m": 31.4,
                "weather_code": 2
              }
            }
        """.trimIndent()

        val info = OpenMeteoWeatherClient.parseWeatherJson(json, 1000L)
        assertEquals(31, info.temperatureC)
        assertEquals("Partly Cloudy", info.conditionLabel)
    }

    @Test
    fun `solar calculator detects Kuala Lumpur noon as daytime and midnight as nighttime`() {
        val myTz = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
        val noon = Calendar.getInstance(myTz).apply {
            set(2026, Calendar.DECEMBER, 18, 13, 0, 0)
        }
        val midnight = Calendar.getInstance(myTz).apply {
            set(2026, Calendar.DECEMBER, 18, 2, 0, 0)
        }

        assertTrue(SolarThemeCalculator.isDaytime(3.1390, 101.6869, noon))
        assertFalse(SolarThemeCalculator.isDaytime(3.1390, 101.6869, midnight))
    }
}
