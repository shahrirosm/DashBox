package app.shahrirosm.dashbox.core.lyrics

/**
 * Cleans noisy AVRCP / YouTube / Spotify track strings so LRCLIB lookups succeed reliably.
 */
object TrackMetadataSanitizer {

    private val BRACKET_NOISE = Regex(
        """\s*[\(\[](?:official\s*(?:music\s*)?video|official\s*audio|lyric(?:s)?\s*video|lyrics|audio|hd|4k|hq|visualizer|remaster(?:ed)?(?:\s*\d{4})?|explicit|clean|radio\s*edit|feat\.?[^)\]]*|ft\.?[^)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val DASH_NOISE = Regex(
        """\s*-\s*(?:remaster(?:ed)?(?:\s*\d{4})?|radio\s*edit|single\s*version|album\s*version|live.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE = Regex("""\s+""")

    private val UNKNOWN_ARTISTS = setOf(
        "unknown",
        "unknown artist",
        "<unknown>",
        "various artists",
        "n/a",
        "null"
    )

    fun cleanTitle(raw: String): String {
        return raw
            .replace(BRACKET_NOISE, "")
            .replace(DASH_NOISE, "")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun cleanArtist(raw: String): String {
        val cleaned = raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(MULTI_SPACE, " ")
            .trim()
        return if (cleaned.lowercase() in UNKNOWN_ARTISTS) "" else cleaned
    }

    fun normalizeForMatch(value: String): String {
        return value.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(MULTI_SPACE, " ")
            .trim()
    }
}
