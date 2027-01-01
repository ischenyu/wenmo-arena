package top.wenmo.arena.feature.room

import org.junit.Assert.assertTrue
import org.junit.Test

class RoomShareTest {

    @Test
    fun testInviteLinkPointsToRoomRoute() {
        val mLink = roomInviteLink("ABC123")
        assertTrue(mLink.endsWith("/room/ABC123"))
        assertTrue(mLink.startsWith("https://"))
    }

    @Test
    fun testShareTextContainsCodeAndLink() {
        val mText = roomShareText("ABC123")
        assertTrue(mText.contains("房间号：ABC123"))
        assertTrue(mText.contains("/room/ABC123"))
        assertTrue(mText.contains("语文大比拼"))
    }
}
