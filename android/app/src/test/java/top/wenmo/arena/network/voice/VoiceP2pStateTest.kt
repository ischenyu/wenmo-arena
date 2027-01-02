package top.wenmo.arena.network.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceP2pStateTest {

    @Test
    fun testVoiceStateDefaultsPreferP2p() {
        val mState = VoiceState()
        assertEquals(VOICE_MODE_P2P, mState.mode)
        assertFalse(mState.enabled)
        assertNull(mState.fallbackNotice)
        assertTrue(mState.peerStatuses.isEmpty())
        assertFalse(mState.listenOnly)
    }

    @Test
    fun testModeAndStatusConstantsAreDistinct() {
        assertNotEquals(VOICE_MODE_P2P, VOICE_MODE_RELAY)
        assertEquals("p2p", VOICE_MODE_P2P)
        assertEquals("relay", VOICE_MODE_RELAY)
        val mStatuses = setOf(
            WebRtcP2p.STATUS_NEW,
            WebRtcP2p.STATUS_CONNECTING,
            WebRtcP2p.STATUS_CONNECTED,
            WebRtcP2p.STATUS_FAILED
        )
        assertEquals(4, mStatuses.size)
    }

    @Test
    fun testCopyKeepsFallbackAndMode() {
        val mRelay = VoiceState(enabled = true, mode = VOICE_MODE_RELAY, fallbackNotice = "已切换服务器中转")
        assertTrue(mRelay.enabled)
        assertEquals(VOICE_MODE_RELAY, mRelay.mode)
        assertEquals("已切换服务器中转", mRelay.fallbackNotice)
    }
}
