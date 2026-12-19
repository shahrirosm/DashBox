package app.shahrirosm.dashbox.feature.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class RadioBrowserClientTest {

    @Test
    fun `parses https stations and filters http and playlist files`() {
        val sampleJson = """
            [
              {
                "stationuuid": "1",
                "name": "SomaFM Groove Salad",
                "url_resolved": "https://ice2.somafm.com/groovesalad-128-mp3",
                "countrycode": "US",
                "tags": "ambient,chill",
                "bitrate": 128,
                "codec": "MP3"
              },
              {
                "stationuuid": "2",
                "name": "Cleartext Radio",
                "url_resolved": "http://insecure.example.com/stream",
                "bitrate": 128
              },
              {
                "stationuuid": "3",
                "name": "Playlist File",
                "url_resolved": "https://example.com/stream.pls",
                "bitrate": 128
              }
            ]
        """.trimIndent()

        val stations = RadioBrowserClient.parseStationsJson(sampleJson)
        assertEquals(1, stations.size)
        assertEquals("SomaFM Groove Salad", stations[0].name)
        assertEquals(128, stations[0].bitrateKbps)
    }
}
