package app.shahrirosm.dashbox.core.mcu

import org.junit.Assert.assertEquals
import org.junit.Test

class TopwayId3CleanerTest {

    @Test
    fun `strips trailing Topway UART buffer digits from artist names while keeping real numbers`() {
        assertEquals("Joji", TopwayTwUtilBridge.cleanTopwayId3Field("Joji11719"))
        assertEquals("Meet Uncle Hussain", TopwayTwUtilBridge.cleanTopwayId3Field("Meet Uncle Hussain"))
        assertEquals("Die For You", TopwayTwUtilBridge.cleanTopwayId3Field("Die For You"))
        assertEquals("Maroon 5", TopwayTwUtilBridge.cleanTopwayId3Field("Maroon 5"))
        assertEquals("Blink-182", TopwayTwUtilBridge.cleanTopwayId3Field("Blink-182"))
        assertEquals("", TopwayTwUtilBridge.cleanTopwayId3Field("21959064"))
    }
}
