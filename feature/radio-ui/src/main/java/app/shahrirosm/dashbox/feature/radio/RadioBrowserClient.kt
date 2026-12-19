package app.shahrirosm.dashbox.feature.radio

import app.shahrirosm.dashbox.core.model.RadioStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException

/**
 * Lightweight client for the community Radio Browser API (zero Retrofit/Gson overhead).
 * Automatically falls back across public mirrors if one is unreachable.
 */
class RadioBrowserClient(
    private val httpClient: OkHttpClient
) {

    private val mirrors = listOf(
        "https://de1.api.radio-browser.info",
        "https://fr1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info"
    )

    suspend fun fetchStations(
        countryCode: String? = "MY",
        tag: String? = null,
        limit: Int = 30
    ): List<RadioStation> =
        withContext(Dispatchers.IO) {
            var lastError: IOException? = null
            for (mirror in mirrors) {
                try {
                    val urlBuilder = when {
                        !tag.isNullOrBlank() -> {
                            "$mirror/json/stations/bytag/${tag.lowercase()}".toHttpUrl().newBuilder()
                                .addQueryParameter("limit", limit.toString())
                                .addQueryParameter("order", "clickcount")
                                .addQueryParameter("reverse", "true")
                        }
                        !countryCode.isNullOrBlank() -> {
                            "$mirror/json/stations/bycountrycodeexact/${countryCode.uppercase()}".toHttpUrl().newBuilder()
                                .addQueryParameter("limit", limit.toString())
                                .addQueryParameter("order", "clickcount")
                                .addQueryParameter("reverse", "true")
                        }
                        else -> {
                            "$mirror/json/stations/topclick/$limit".toHttpUrl().newBuilder()
                        }
                    }
                    urlBuilder.addQueryParameter("hidebroken", "true")

                    val request = Request.Builder().url(urlBuilder.build()).get().build()
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("Radio Browser HTTP ${response.code}")
                        }
                        val body = response.body?.string().orEmpty()
                        return@withContext parseStationsJson(body)
                    }
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw lastError ?: IOException("Unable to reach Radio Browser API")
        }

    companion object {
        internal fun parseStationsJson(json: String): List<RadioStation> {
            if (json.isBlank()) return emptyList()
            val array = JSONArray(json)
            val stations = ArrayList<RadioStation>(array.length())
            val seenUrls = HashSet<String>(array.length())

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url_resolved").ifBlank { obj.optString("url") }.trim()
                // Prefer direct HTTPS audio streams (avoid cleartext blocked by network_security_config)
                if (!url.startsWith("https://")) continue
                if (url.endsWith(".pls", ignoreCase = true) || url.endsWith(".m3u", ignoreCase = true)) continue
                if (!seenUrls.add(url)) continue

                val name = obj.optString("name", "").trim()
                if (name.isBlank()) continue

                stations.add(
                    RadioStation(
                        id = obj.optString("stationuuid", url),
                        name = name,
                        streamUrl = url,
                        country = obj.optString("countrycode", ""),
                        tags = obj.optString("tags", ""),
                        bitrateKbps = obj.optInt("bitrate", 0),
                        codec = obj.optString("codec", "")
                    )
                )
            }
            return stations
        }
    }
}
