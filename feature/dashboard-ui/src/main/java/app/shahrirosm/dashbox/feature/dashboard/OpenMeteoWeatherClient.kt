package app.shahrirosm.dashbox.feature.dashboard

import app.shahrirosm.dashbox.core.model.WeatherInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Lightweight Open-Meteo weather client (free, no API key, ~300-byte JSON).
 * Defaults to Kuala Lumpur (3.1390, 101.6869) until the head unit gets a GPS fix.
 */
class OpenMeteoWeatherClient(
    private val httpClient: OkHttpClient
) {
    @Volatile
    private var cached: WeatherInfo? = null

    suspend fun getWeather(
        latitude: Double = DEFAULT_MY_LAT,
        longitude: Double = DEFAULT_MY_LON,
        forceRefresh: Boolean = false
    ): WeatherInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cached
        if (!forceRefresh && existing != null && (now - existing.updatedAtMs) < CACHE_TTL_MS) {
            return@withContext existing
        }

        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", String.format(java.util.Locale.US, "%.4f", latitude))
            .addQueryParameter("longitude", String.format(java.util.Locale.US, "%.4f", longitude))
            .addQueryParameter("current", "temperature_2m,weather_code")
            .build()

        val request = Request.Builder().url(url).get().build()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Open-Meteo HTTP ${response.code}")
                val body = response.body?.string().orEmpty()
                val parsed = parseWeatherJson(body, now)
                cached = parsed
                return@withContext parsed
            }
        } catch (_: Exception) {
            return@withContext existing
        }
    }

    companion object {
        const val DEFAULT_MY_LAT = 3.1390
        const val DEFAULT_MY_LON = 101.6869
        private const val CACHE_TTL_MS = 30 * 60 * 1000L

        internal fun parseWeatherJson(json: String, timestampMs: Long): WeatherInfo {
            val root = JSONObject(json)
            val current = root.getJSONObject("current")
            val tempC = current.optDouble("temperature_2m", 30.0).roundToInt()
            val code = current.optInt("weather_code", 0)
            val (icon, label) = mapWmoCode(code)
            return WeatherInfo(
                temperatureC = tempC,
                conditionLabel = label,
                conditionIcon = icon,
                updatedAtMs = timestampMs
            )
        }

        internal fun mapWmoCode(code: Int): Pair<String, String> = when (code) {
            0 -> "☀" to "Clear"
            1, 2 -> "⛅" to "Partly Cloudy"
            3 -> "☁" to "Cloudy"
            45, 48 -> "🌫" to "Foggy"
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧" to "Rain"
            95, 96, 99 -> "⛈" to "Thunderstorm"
            else -> "⛅" to "Fair"
        }
    }
}
