package app.shahrirosm.dashbox.feature.radio

import app.shahrirosm.dashbox.core.model.TrackIdentity

/**
 * Parses Shoutcast / Icecast ICY StreamTitle strings (e.g. "Fleetwood Mac - The Chain")
 * into clean [TrackIdentity] objects for LRCLIB lyrics lookup while filtering out
 * station jingles, URLs, and ad placeholders.
 */
object IcyMetadataParser {

    private val JINGLE_PATTERNS = listOf(
        "http://",
        "https://",
        "www.",
        ".com",
        ".fm",
        "commercial",
        "advert",
        "station id",
        "now playing",
        "listen live"
    )

    fun parse(rawStreamTitle: String?, stationName: String? = null): TrackIdentity? {
        val cleaned = rawStreamTitle?.trim().orEmpty()
        if (cleaned.length < 3) return null

        val lower = cleaned.lowercase()
        if (JINGLE_PATTERNS.any { lower.contains(it) }) return null
        if (!stationName.isNullOrBlank() && lower == stationName.trim().lowercase()) return null

        // Standard ICY format: "Artist - Title"
        val dashIdx = cleaned.indexOf(" - ")
        if (dashIdx > 0 && dashIdx + 3 < cleaned.length) {
            val artist = cleaned.substring(0, dashIdx).trim()
            val title = cleaned.substring(dashIdx + 3).trim()
            if (artist.isNotBlank() && title.isNotBlank()) {
                return TrackIdentity(title = title, artist = artist, durationMs = 0L)
            }
        }

        // Fallback if stream omits artist separator
        return TrackIdentity(title = cleaned, artist = "", durationMs = 0L)
    }
}
