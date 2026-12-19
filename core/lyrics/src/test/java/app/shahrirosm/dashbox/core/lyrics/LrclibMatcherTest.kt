package app.shahrirosm.dashbox.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LrclibMatcherTest {

    @Test
    fun `sanitizer strips youtube and remastered noise`() {
        assertEquals(
            "Blinding Lights",
            TrackMetadataSanitizer.cleanTitle("Blinding Lights (Official Music Video)")
        )
        assertEquals(
            "Bohemian Rhapsody",
            TrackMetadataSanitizer.cleanTitle("Bohemian Rhapsody - Remastered 2011")
        )
        assertEquals(
            "The Weeknd",
            TrackMetadataSanitizer.cleanArtist("The Weeknd - Topic")
        )
        assertEquals("", TrackMetadataSanitizer.cleanArtist("Unknown Artist"))
    }

    @Test
    fun `candidate selector prefers synced lyrics over plain lyrics`() {
        val json = """
            [
              {
                "id": 1,
                "trackName": "The Chain",
                "artistName": "Fleetwood Mac",
                "duration": 269,
                "instrumental": false,
                "plainLyrics": "Plain only",
                "syncedLyrics": null
              },
              {
                "id": 2,
                "trackName": "The Chain",
                "artistName": "Fleetwood Mac",
                "duration": 270,
                "instrumental": false,
                "plainLyrics": "Plain",
                "syncedLyrics": "[00:12.00] Synced!"
              }
            ]
        """.trimIndent()

        val candidates = LrclibClient.parseRecordArray(json)
        val best = LrclibClient.selectBestCandidate(
            candidates = candidates,
            targetTitle = "The Chain",
            targetArtist = "Fleetwood Mac",
            targetDurationSec = 0 // AVRCP omitted duration
        )

        assertNotNull(best)
        assertEquals(2L, best?.id)
    }

    @Test
    fun `recovers truncated Topway BT title fragment via substring match`() {
        val json = """
            [
              {
                "id": 10,
                "trackName": "Pokok",
                "artistName": "Meet Uncle Hussain",
                "duration": 213,
                "instrumental": false,
                "syncedLyrics": "[00:23.00] Tersesat"
              },
              {
                "id": 20,
                "trackName": "Lagu Untukmu",
                "artistName": "Meet Uncle Hussain",
                "duration": 250,
                "instrumental": false,
                "syncedLyrics": "[00:15.00] Lagu untukmu"
              }
            ]
        """.trimIndent()

        val all = LrclibClient.parseRecordArray(json)
        val frag = TrackMetadataSanitizer.normalizeForMatch("tukmu")
        val filtered = all.filter {
            TrackMetadataSanitizer.normalizeForMatch(it.trackName).contains(frag)
        }
        val best = LrclibClient.selectBestCandidate(filtered, "tukmu", "Meet Uncle Hussain", 0)
        assertNotNull(best)
        assertEquals("Lagu Untukmu", best?.trackName)
    }
}
