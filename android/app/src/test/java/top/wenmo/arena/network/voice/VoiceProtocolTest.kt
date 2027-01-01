package top.wenmo.arena.network.voice

import kotlinx.serialization.json.Json
import top.wenmo.arena.network.VoiceRosterDto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 语音中转帧编解码与服务器中转语音名单解码测试（对照 docs/VOICE.md） */
class VoiceProtocolTest {

    private val mJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun testBuildFrameHeaderLayout() {
        val mPcm = ByteArray(640) { (it and 0x7F).toByte() }
        val mFrame = VoiceFrameCodec.build(mSeq = 0x01020304L, mPcm = mPcm)
        assertEquals(10 + 640, mFrame.size)
        assertEquals(0x56, mFrame[0].toInt() and 0xFF)
        assertEquals(0x4D, mFrame[1].toInt() and 0xFF)
        assertEquals(1, mFrame[2].toInt() and 0xFF)
        assertEquals(0, mFrame[3].toInt()) // 发送端 slot 恒为 0，由服务端覆写
        // seq 小端
        assertEquals(0x04, mFrame[4].toInt() and 0xFF)
        assertEquals(0x03, mFrame[5].toInt() and 0xFF)
        assertEquals(0x02, mFrame[6].toInt() and 0xFF)
        assertEquals(0x01, mFrame[7].toInt() and 0xFF)
        assertEquals(0, mFrame[8].toInt())
        assertEquals(0, mFrame[9].toInt())
        assertArrayEquals(mPcm, mFrame.copyOfRange(10, 650))
    }

    @Test
    fun testParseRewritesSlotFromServer() {
        val mPcm = ByteArray(640) { (it % 50).toByte() }
        val mBuilt = VoiceFrameCodec.build(mSeq = 7L, mPcm = mPcm)
        // 模拟服务端改写 slot=3
        mBuilt[3] = 3
        val mParsed = VoiceFrameCodec.parse(mBuilt)
        assertNotNull(mParsed)
        assertEquals(3, mParsed!!.slot)
        assertEquals(7L, mParsed.seq)
        assertArrayEquals(mPcm, mParsed.pcm)
    }

    @Test
    fun testParseRejectsInvalidFrames() {
        assertNull(VoiceFrameCodec.parse(ByteArray(0)))
        assertNull(VoiceFrameCodec.parse(ByteArray(10))) // 没有 PCM
        val mWrongMagic = ByteArray(12)
        mWrongMagic[0] = 0x00
        mWrongMagic[1] = 0x4D
        mWrongMagic[2] = 1
        assertNull(VoiceFrameCodec.parse(mWrongMagic))
        val mWrongVersion = ByteArray(12)
        mWrongVersion[0] = 0x56
        mWrongVersion[1] = 0x4D
        mWrongVersion[2] = 2
        assertNull(VoiceFrameCodec.parse(mWrongVersion))
        assertNull(VoiceFrameCodec.parse(ByteArray(VoiceFrameCodec.MAX_FRAME_BYTES + 1)))
    }

    @Test
    fun testPcmShortRoundTrip() {
        val mShorts = shortArrayOf(0, 1, -1, 32767, -32768, 1234)
        val mBytes = VoiceFrameCodec.shortsToBytes(mShorts, mShorts.size)
        assertEquals(12, mBytes.size)
        assertArrayEquals(mShorts, VoiceFrameCodec.bytesToShorts(mBytes))
    }

    @Test
    fun testRmsLevelNormalized() {
        assertEquals(0f, VoiceFrameCodec.rmsLevel(ByteArray(640)), 1e-6f)
        // 满幅方波 RMS = 1
        val mFull = ShortArray(320) { Short.MAX_VALUE }
        val mFullBytes = VoiceFrameCodec.shortsToBytes(mFull, 320)
        assertEquals(1f, VoiceFrameCodec.rmsLevel(mFullBytes), 0.01f)
        // 半幅 RMS ≈ 0.5
        val mHalf = ShortArray(320) { 16384 }
        val mHalfBytes = VoiceFrameCodec.shortsToBytes(mHalf, 320)
        assertEquals(0.5f, VoiceFrameCodec.rmsLevel(mHalfBytes), 0.01f)
        assertTrue(VoiceFrameCodec.rmsLevel(mHalfBytes, 0, 0) == 0f)
    }

    @Test
    fun testFrameDurationMatches20ms() {
        assertEquals(20, VoiceFrameCodec.FRAME_DURATION_MS)
        assertEquals(VoiceFrameCodec.SAMPLE_RATE / 50, VoiceFrameCodec.FRAME_SAMPLES)
        assertEquals(VoiceFrameCodec.FRAME_SAMPLES * 2, VoiceFrameCodec.FRAME_BYTES)
    }

    @Test
    fun testVoiceRosterDecode() {
        val mRosterJson = """
            {"participants":[{"userId":5,"nickname":"甲","slot":1,"mode":"relay","muted":false},
                             {"userId":7,"nickname":"乙","slot":2,"mode":"p2p","muted":true}],
             "relay":true,"serverNow":1790000000000}
        """.trimIndent()
        val mRoster = mJson.decodeFromString(VoiceRosterDto.serializer(), mRosterJson)
        assertEquals(2, mRoster.participants.size)
        assertEquals(5L, mRoster.participants[0].userId)
        assertEquals(1, mRoster.participants[0].slot)
        assertEquals("relay", mRoster.participants[0].mode)
        assertTrue(mRoster.participants[1].muted)
        assertTrue(mRoster.relay)
    }

    @Test
    fun testVoiceRequestsPayload() {
        assertEquals(
            """{"mode":"relay"}""",
            mJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(),
                kotlinx.serialization.json.buildJsonObject {
                    put("mode", kotlinx.serialization.json.JsonPrimitive("relay"))
                })
        )
    }
}
