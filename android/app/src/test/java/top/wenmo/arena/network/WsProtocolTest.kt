package top.wenmo.arena.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WebSocket 消息构造与帧解析测试（对照 docs/PROTOCOL.md） */
class WsProtocolTest {

    private val mJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun testPingPayload() {
        val mPayload = WsRequests.ping(1700000000000L)
        val mEncoded = mJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), mPayload)
        assertTrue(mEncoded.contains("\"clientTs\":1700000000000"))
    }

    @Test
    fun testJoinRoomPayload() {
        val mEncoded = mJson.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            WsRequests.joinRoom("123456")
        )
        assertTrue(mEncoded.contains("\"code\":\"123456\""))
    }

    @Test
    fun testAnswerPayloadChoiceAndText() {
        val mChoice = WsRequests.answer(index = 2)
        assertNotNull(mChoice["index"])
        assertFalse(mChoice.containsKey("text"))

        val mText = WsRequests.answer(text = "床前明月光")
        assertEquals(JsonPrimitive("床前明月光"), mText["text"])
        assertFalse(mText.containsKey("index"))
    }

    @Test
    fun testFullEnvelopeEncodeDecode() {
        val mFrame = buildJsonObject {
            put("type", WsRequests.TYPE_CHAT)
            put("payload", WsRequests.chat("大家好"))
        }
        val mText = mJson.encodeToString(JsonObject.serializer(), mFrame)
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Envelope)
        val mEnvelope = (mParsed as WsFrame.Envelope).envelope
        assertEquals(WsRequests.TYPE_CHAT, mEnvelope.type)
        assertEquals(JsonPrimitive("大家好"), mEnvelope.payload?.get("content"))
    }

    @Test
    fun testParsePong() {
        val mText = """{"type":"pong","payload":{"clientTs":1700000000000,"serverTs":1700000000040,"online":12}}"""
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Pong)
        assertEquals(1700000000000L, (mParsed as WsFrame.Pong).clientTs)
        assertEquals(12, mParsed.online)
    }

    @Test
    fun testParseEnvelopeTs() {
        val mText = """{"type":"question","ts":1700000000123,"payload":{"question":{"id":1}}}"""
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Envelope)
        val mEnvelope = (mParsed as WsFrame.Envelope).envelope
        assertEquals(1700000000123L, mEnvelope.ts)
        assertEquals("question", mEnvelope.type)
    }

    @Test
    fun testParseToast() {
        val mText = """{"type":"toast","payload":{"level":"success","message":"语音已开启"}}"""
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Toast)
        assertEquals("success", (mParsed as WsFrame.Toast).level)
        assertEquals("语音已开启", mParsed.message)
    }

    @Test
    fun testRoomStateNullPayloadKeepsEnvelope() {
        val mText = """{"type":"room_state","payload":{"room":null},"ts":1700000000200}"""
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Envelope)
        val mEnvelope = (mParsed as WsFrame.Envelope).envelope
        assertEquals("room_state", mEnvelope.type)
        assertEquals(true, mEnvelope.payload?.get("room") is kotlinx.serialization.json.JsonNull)
    }

    @Test
    fun testParseError() {
        val mText = """{"type":"error","payload":{"code":"join_failed","message":"房间已满"}}"""
        val mParsed = WsFrameParser.parse(mJson, mText)
        assertTrue(mParsed is WsFrame.Error)
        assertEquals("join_failed", (mParsed as WsFrame.Error).code)
        assertEquals("房间已满", mParsed.message)
    }

    @Test
    fun testParseMalformedReturnsNull() {
        assertNullFrame("not-json")
        assertNullFrame("""{"payload":{"a":1}}""")
        assertNullFrame("""{"type":123}""")
    }

    private fun assertNullFrame(mText: String) {
        assertTrue(WsFrameParser.parse(mJson, mText) == null)
    }
}
