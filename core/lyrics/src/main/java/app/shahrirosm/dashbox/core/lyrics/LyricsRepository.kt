package app.shahrirosm.dashbox.core.lyrics

import app.shahrirosm.dashbox.core.model.LyricLine
import app.shahrirosm.dashbox.core.model.LyricsDocument
import app.shahrirosm.dashbox.core.model.LyricsLoadState
import app.shahrirosm.dashbox.core.model.TrackIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class LyricsRepository(
    private val client: LrclibClient,
    private val cacheDb: LyricsCacheDb
) {

    suspend fun loadLyrics(track: TrackIdentity, forceRefresh: Boolean = false): LyricsLoadState {
        if (!track.isValid) return LyricsLoadState.Idle

        return withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                val cached = cacheDb.get(track.cacheKey)
                if (cached != null) {
                    return@withContext if (cached.isInstrumental && !cached.hasSyncedLyrics && !cached.hasPlainLyrics) {
                        LyricsLoadState.Instrumental(track)
                    } else {
                        LyricsLoadState.Loaded(cached)
                    }
                }
            }

            try {
                val fetched = client.fetchLyrics(track)
                    ?: return@withContext LyricsLoadState.NotFound(track)

                val serializedLrc = serializeLinesToLrc(fetched.syncedLines)
                cacheDb.put(fetched, serializedLrc)

                if (fetched.isInstrumental && !fetched.hasSyncedLyrics && !fetched.hasPlainLyrics) {
                    LyricsLoadState.Instrumental(track)
                } else if (!fetched.hasSyncedLyrics && !fetched.hasPlainLyrics) {
                    LyricsLoadState.NotFound(track)
                } else {
                    LyricsLoadState.Loaded(fetched)
                }
            } catch (e: IOException) {
                LyricsLoadState.Error(track, e.message ?: "Network error")
            } catch (e: Exception) {
                LyricsLoadState.Error(track, e.message ?: "Failed to parse lyrics")
            }
        }
    }

    suspend fun getSavedOffsetMs(trackKey: String): Long? = withContext(Dispatchers.IO) {
        cacheDb.getTrackOffsetMs(trackKey)
    }

    suspend fun saveTrackOffsetMs(trackKey: String, offsetMs: Long) = withContext(Dispatchers.IO) {
        cacheDb.saveTrackOffsetMs(trackKey, offsetMs)
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cacheDb.clearAll()
    }

    private fun serializeLinesToLrc(lines: List<LyricLine>): String? {
        if (lines.isEmpty()) return null
        val sb = StringBuilder(lines.size * 32)
        for (line in lines) {
            val totalSec = line.timestampMs / 1000L
            val min = totalSec / 60L
            val sec = totalSec % 60L
            val hundredths = (line.timestampMs % 1000L) / 10L
            sb.append('[')
                .append(min.toString().padStart(2, '0'))
                .append(':')
                .append(sec.toString().padStart(2, '0'))
                .append('.')
                .append(hundredths.toString().padStart(2, '0'))
                .append("] ")
                .append(line.text)
                .append('\n')
        }
        return sb.toString()
    }
}
