package app.shahrirosm.dashbox.core.lyrics

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.shahrirosm.dashbox.core.model.LyricsDocument

/**
 * Zero-dependency SQLite cache for LRCLIB lyrics and per-track Bluetooth sync offsets.
 * Capped at [MAX_CACHED_TRACKS] entries with automatic LRU eviction to protect head unit eMMC.
 */
class LyricsCacheDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_LYRICS (
                track_key TEXT PRIMARY KEY,
                track_name TEXT NOT NULL,
                artist_name TEXT NOT NULL,
                synced_lrc TEXT,
                plain_lyrics TEXT,
                instrumental INTEGER NOT NULL DEFAULT 0,
                duration_sec INTEGER NOT NULL DEFAULT 0,
                manual_offset_ms INTEGER,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_lyrics_updated_at ON $TABLE_LYRICS(updated_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_LYRICS")
        onCreate(db)
    }

    fun get(trackKey: String): LyricsDocument? {
        val db = readableDatabase
        db.query(
            TABLE_LYRICS,
            arrayOf(
                "track_key",
                "track_name",
                "artist_name",
                "synced_lrc",
                "plain_lyrics",
                "instrumental",
                "duration_sec"
            ),
            "track_key = ?",
            arrayOf(trackKey),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val syncedRaw = cursor.getString(3)
            val plain = cursor.getString(4)
            return LyricsDocument(
                trackKey = cursor.getString(0),
                trackName = cursor.getString(1),
                artistName = cursor.getString(2),
                syncedLines = LrcParser.parse(syncedRaw),
                plainLyrics = plain,
                isInstrumental = cursor.getInt(5) == 1,
                durationSec = cursor.getInt(6),
                fromCache = true
            )
        }
    }

    fun put(document: LyricsDocument, rawSyncedLrc: String?) {
        val db = writableDatabase
        val existingOffset = getTrackOffsetMs(document.trackKey)
        val values = ContentValues().apply {
            put("track_key", document.trackKey)
            put("track_name", document.trackName)
            put("artist_name", document.artistName)
            put("synced_lrc", rawSyncedLrc)
            put("plain_lyrics", document.plainLyrics)
            put("instrumental", if (document.isInstrumental) 1 else 0)
            put("duration_sec", document.durationSec)
            if (existingOffset != null) put("manual_offset_ms", existingOffset)
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict(TABLE_LYRICS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        pruneIfNeeded(db)
    }

    fun getTrackOffsetMs(trackKey: String): Long? {
        val db = readableDatabase
        db.query(
            TABLE_LYRICS,
            arrayOf("manual_offset_ms"),
            "track_key = ?",
            arrayOf(trackKey),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) return null
            return cursor.getLong(0)
        }
    }

    fun saveTrackOffsetMs(trackKey: String, offsetMs: Long) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("manual_offset_ms", offsetMs)
            put("updated_at", System.currentTimeMillis())
        }
        db.update(TABLE_LYRICS, values, "track_key = ?", arrayOf(trackKey))
    }

    fun clearAll() {
        writableDatabase.delete(TABLE_LYRICS, null, null)
    }

    private fun pruneIfNeeded(db: SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM $TABLE_LYRICS
            WHERE track_key NOT IN (
                SELECT track_key FROM $TABLE_LYRICS
                ORDER BY updated_at DESC
                LIMIT $MAX_CACHED_TRACKS
            )
            """.trimIndent()
        )
    }

    companion object {
        private const val DB_NAME = "dashbox_lyrics_cache.db"
        private const val DB_VERSION = 1
        private const val TABLE_LYRICS = "lyrics_cache"
        private const val MAX_CACHED_TRACKS = 500
    }
}
