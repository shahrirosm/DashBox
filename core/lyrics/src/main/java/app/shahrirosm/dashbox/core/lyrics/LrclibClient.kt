package app.shahrirosm.dashbox.core.lyrics

import app.shahrirosm.dashbox.core.model.LyricsDocument
import app.shahrirosm.dashbox.core.model.TrackIdentity
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal data class LrclibRecord(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String?,
    val durationSec: Int,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?
)

class LrclibClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = "https://lrclib.net"
) {

    @Throws(IOException::class)
    fun fetchLyrics(track: TrackIdentity): LyricsDocument? {
        val cleanedTitle = TrackMetadataSanitizer.cleanTitle(track.title)
        val cleanedArtist = TrackMetadataSanitizer.cleanArtist(track.artist)
        if (cleanedTitle.isBlank()) return null

        val durationSec = (track.durationMs / 1000L).toInt()

        // Stage 1: Exact /api/get when artist and duration are available
        if (cleanedArtist.isNotBlank() && durationSec > 0) {
            val exact = requestGet(cleanedTitle, cleanedArtist, track.album, durationSec)
            if (exact != null && (!exact.syncedLyrics.isNullOrBlank() || !exact.plainLyrics.isNullOrBlank() || exact.instrumental)) {
                return exact.toDocument(track.cacheKey)
            }
        }

        // Stage 2: Structured /api/search fallback (handles missing AVRCP duration or slight title variance)
        val structuredCandidates = requestSearch(
            trackName = cleanedTitle,
            artistName = cleanedArtist.ifBlank { null },
            freeQuery = null
        )
        val bestStructured = selectBestCandidate(
            candidates = structuredCandidates,
            targetTitle = cleanedTitle,
            targetArtist = cleanedArtist,
            targetDurationSec = durationSec
        )
        if (bestStructured != null) {
            return bestStructured.toDocument(track.cacheKey)
        }

        // Stage 3: Broad free-text query fallback when AVRCP bundles "Artist - Title" or minor mismatches
        val freeQuery = listOf(cleanedArtist, cleanedTitle).filter { it.isNotBlank() }.joinToString(" ")
        val broadCandidates = requestSearch(trackName = null, artistName = null, freeQuery = freeQuery)
        val bestBroad = selectBestCandidate(
            candidates = broadCandidates,
            targetTitle = cleanedTitle,
            targetArtist = cleanedArtist,
            targetDurationSec = durationSec
        )
        if (bestBroad != null) {
            return bestBroad.toDocument(track.cacheKey)
        }

        // Stage 4: Topway BT UART truncated-title recovery (e.g. title="tukmu", artist="Meet Uncle Hussain")
        // Queries by artist and matches candidates whose trackName contains the truncated fragment.
        if (cleanedArtist.isNotBlank() && cleanedTitle.length >= 3) {
            val artistCandidates = requestSearch(trackName = null, artistName = null, freeQuery = cleanedArtist)
            val normFrag = TrackMetadataSanitizer.normalizeForMatch(cleanedTitle)
            val substringMatches = artistCandidates.filter { rec ->
                val normTrack = TrackMetadataSanitizer.normalizeForMatch(rec.trackName)
                normFrag.isNotBlank() && normTrack.contains(normFrag)
            }
            val bestRecovered = selectBestCandidate(
                candidates = substringMatches,
                targetTitle = cleanedTitle,
                targetArtist = cleanedArtist,
                targetDurationSec = durationSec
            )
            if (bestRecovered != null) {
                return bestRecovered.toDocument(track.cacheKey)
            }
        }

        return null
    }

    private fun requestGet(
        trackName: String,
        artistName: String,
        albumName: String?,
        durationSec: Int
    ): LrclibRecord? {
        val urlBuilder = "$baseUrl/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)
            .addQueryParameter("artist_name", artistName)
            .addQueryParameter("duration", durationSec.toString())
        if (!albumName.isNullOrBlank()) {
            urlBuilder.addQueryParameter("album_name", albumName)
        }
        val body = executeGet(urlBuilder.build()) ?: return null
        return parseRecord(JSONObject(body))
    }

    private fun requestSearch(
        trackName: String?,
        artistName: String?,
        freeQuery: String?
    ): List<LrclibRecord> {
        val urlBuilder = "$baseUrl/api/search".toHttpUrl().newBuilder()
        if (!freeQuery.isNullOrBlank()) {
            urlBuilder.addQueryParameter("q", freeQuery)
        } else {
            if (!trackName.isNullOrBlank()) urlBuilder.addQueryParameter("track_name", trackName)
            if (!artistName.isNullOrBlank()) urlBuilder.addQueryParameter("artist_name", artistName)
        }
        val body = executeGet(urlBuilder.build()) ?: return emptyList()
        return parseRecordArray(body)
    }

    private fun executeGet(url: HttpUrl): String? {
        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) {
                throw IOException("LRCLIB HTTP ${response.code}")
            }
            return response.body?.string()
        }
    }

    private fun LrclibRecord.toDocument(trackKey: String): LyricsDocument {
        return LyricsDocument(
            trackKey = trackKey,
            trackName = trackName,
            artistName = artistName,
            syncedLines = LrcParser.parse(syncedLyrics),
            plainLyrics = plainLyrics,
            isInstrumental = instrumental,
            durationSec = durationSec,
            fromCache = false
        )
    }

    companion object {
        internal fun parseRecordArray(json: String): List<LrclibRecord> {
            val array = JSONArray(json)
            val result = ArrayList<LrclibRecord>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                result.add(parseRecord(obj))
            }
            return result
        }

        internal fun parseRecord(obj: JSONObject): LrclibRecord {
            return LrclibRecord(
                id = obj.optLong("id", 0L),
                trackName = obj.optString("trackName", ""),
                artistName = obj.optString("artistName", ""),
                albumName = obj.optNullableString("albumName"),
                durationSec = obj.optDouble("duration", 0.0).toInt(),
                instrumental = obj.optBoolean("instrumental", false),
                plainLyrics = obj.optNullableString("plainLyrics"),
                syncedLyrics = obj.optNullableString("syncedLyrics")
            )
        }

        internal fun selectBestCandidate(
            candidates: List<LrclibRecord>,
            targetTitle: String,
            targetArtist: String,
            targetDurationSec: Int
        ): LrclibRecord? {
            if (candidates.isEmpty()) return null
            val normTitle = TrackMetadataSanitizer.normalizeForMatch(targetTitle)
            val normArtist = TrackMetadataSanitizer.normalizeForMatch(targetArtist)

            return candidates.maxByOrNull { record ->
                var score = 0
                if (!record.syncedLyrics.isNullOrBlank()) score += 100
                else if (!record.plainLyrics.isNullOrBlank()) score += 30
                else if (record.instrumental) score += 10

                val recTitle = TrackMetadataSanitizer.normalizeForMatch(record.trackName)
                val recArtist = TrackMetadataSanitizer.normalizeForMatch(record.artistName)

                if (recTitle == normTitle) score += 60
                else if (recTitle.contains(normTitle) || normTitle.contains(recTitle)) score += 30

                if (normArtist.isNotBlank()) {
                    if (recArtist == normArtist) score += 50
                    else if (recArtist.contains(normArtist) || normArtist.contains(recArtist)) score += 25
                }

                if (targetDurationSec > 0 && record.durationSec > 0) {
                    val diff = kotlin.math.abs(targetDurationSec - record.durationSec)
                    when {
                        diff <= 2 -> score += 40
                        diff <= 6 -> score += 20
                        diff > 20 -> score -= 25
                    }
                }
                score
            }
        }

        private fun JSONObject.optNullableString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            val value = optString(key, "")
            return value.ifBlank { null }
        }
    }
}
