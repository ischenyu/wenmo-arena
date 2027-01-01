package top.wenmo.arena.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetTextsTest {

    @Test
    fun testMarkCharFallback() {
        assertEquals("语", WidgetTexts.markChar(null))
        assertEquals("语", WidgetTexts.markChar("   "))
        assertEquals("小", WidgetTexts.markChar("小明"))
    }

    @Test
    fun testWinRateAndStatsLine() {
        assertEquals("—", WidgetTexts.winRateText(0, 0))
        assertEquals("50%", WidgetTexts.winRateText(4, 2))
        assertEquals("66%", WidgetTexts.winRateText(3, 2))
        assertEquals("总积分 1200 · 对局 4 · 胜率 50%", WidgetTexts.statsLine(1200, 4, 2))
    }

    @Test
    fun testRouteWhitelist() {
        assertEquals("practice", WidgetTexts.normalizeRoute("practice"))
        assertEquals("room", WidgetTexts.normalizeRoute("room"))
        assertNull(WidgetTexts.normalizeRoute("https://evil.example"))
        assertNull(WidgetTexts.normalizeRoute(""))
        assertNull(WidgetTexts.normalizeRoute(null))
        assertEquals(2, setOf("practice", "room").size)
        assertEquals("当前访客 · 点击前往我的主页登录", WidgetTexts.subtitle(false))
        assertEquals("点击查看我的主页", WidgetTexts.subtitle(true))
    }
}
