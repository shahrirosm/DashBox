package app.shahrirosm.dashbox.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun `parses standard centisecond, millisecond, and multi-timestamp lines`() {
        val lrc = """
            [ar:Fleetwood Mac]
            [ti:The Chain]
            [00:12.34] Listen to the wind blow
            [00:15.678][01:02.00] Watch the sun rise
            [00:20] Running in the shadows
        """.trimIndent()

        val parsed = LrcParser.parse(lrc)
        assertEquals(4, parsed.size)
        assertEquals(12_340L, parsed[0].timestampMs)
        assertEquals("Listen to the wind blow", parsed[0].text)
        assertEquals(15_678L, parsed[1].timestampMs)
        assertEquals("Watch the sun rise", parsed[1].text)
        assertEquals(20_000L, parsed[2].timestampMs)
        assertEquals("Running in the shadows", parsed[2].text)
        assertEquals(62_000L, parsed[3].timestampMs)
        assertEquals("Watch the sun rise", parsed[3].text)
    }

    @Test
    fun `applies global offset tag`() {
        val lrc = """
            [offset:500]
            [00:10.00] Line one
        """.trimIndent()

        val parsed = LrcParser.parse(lrc)
        assertEquals(1, parsed.size)
        assertEquals(9_500L, parsed[0].timestampMs)
    }

    @Test
    fun `binary search finds active line accurately`() {
        val lines = LrcParser.parse(
            """
            [00:05.00] First
            [00:10.00] Second
            [00:15.50] Third
            """.trimIndent()
        )
        assertEquals(-1, LrcParser.findActiveLineIndex(lines, 4_999L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 9_999L))
        assertEquals(1, LrcParser.findActiveLineIndex(lines, 10_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(lines, 30_000L))
    }
}
