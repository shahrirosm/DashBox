package app.shahrirosm.dashbox.feature.dashboard

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin offline solar elevation calculator (zero network calls)
 * for accurate sunrise/sunset Day/Night theme switching.
 */
object SolarThemeCalculator {

    fun isDaytime(
        latitude: Double? = null,
        longitude: Double? = null,
        calendar: Calendar = Calendar.getInstance()
    ): Boolean {
        if (latitude == null || longitude == null) {
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            return hour in 7..18
        }

        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR)
        val utcCalendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = calendar.timeInMillis
        }
        val utcHours = utcCalendar.get(Calendar.HOUR_OF_DAY) +
            utcCalendar.get(Calendar.MINUTE) / 60.0

        // Approximate solar declination & solar hour angle
        val declRad = Math.toRadians(23.44) * sin(2.0 * PI * (284 + dayOfYear) / 365.0)
        val solarTimeHours = utcHours + (longitude / 15.0)
        val hourAngleRad = Math.toRadians(15.0 * (solarTimeHours - 12.0))
        val latRad = Math.toRadians(latitude)

        val sinElevation = sin(latRad) * sin(declRad) +
            cos(latRad) * cos(declRad) * cos(hourAngleRad)
        val elevationDeg = Math.toDegrees(asin(sinElevation.coerceIn(-1.0, 1.0)))
        return elevationDeg > -1.0
    }
}
