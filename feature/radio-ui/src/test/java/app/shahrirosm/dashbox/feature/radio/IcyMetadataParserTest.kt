package app.shahrirosm.dashbox.feature.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IcyMetadataParserTest {

    @Test
    fun `parses standard artist - title ICY string`() {
        val track = IcyMetadataParser.parse("Fleetwood Mac - The Chain", "Classic Rock FM")
        assertNotNull(track)
        assertEquals("Fleetwood Mac", track?.artist)
        assertEquals("The Chain", track?.title)
        assertEquals(0L, track?.durationMs)
    }

    @Test
    fun `filters out station jingles and URLs`() {
        assertNull(IcyMetadataParser.parse("Visit https://myradio.fm for more!", "MyRadio"))
        assertNull(IcyMetadataParser.parse("Commercial Break", "MyRadio"))
        assertNull(IcyMetadataParser.parse("MyRadio", "MyRadio"))
    }
}
