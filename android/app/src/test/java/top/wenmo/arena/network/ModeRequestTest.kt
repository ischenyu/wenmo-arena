package top.wenmo.arena.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** mode_request 载荷与 mode_result 解析测试 */
class ModeRequestTest {

    private val mJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun testModeRequestPayloadEnvelope() {
        val mPayload = modeRequestPayload("req-1", "practice_start", buildJsonObject {
            put("rounds", JsonPrimitive(10))
            put("subject", JsonPrimitive("chinese"))
        })
        assertEquals("req-1", mPayload["requestId"]?.jsonPrimitive?.content)
        assertEquals("practice_start", mPayload["action"]?.jsonPrimitive?.content)
        assertEquals(10, mPayload["rounds"]?.jsonPrimitive?.intOrNull)
        assertEquals("chinese", mPayload["subject"]?.jsonPrimitive?.content)
    }

    @Test
    fun testWsRequestsModeRequestWorkIdsArray() {
        val mPayload = WsRequests.modeRequest(
            mRequestId = "req-2",
            mAction = "practice_start",
            mWorkIds = listOf(1, 2, 5),
            mQTypes = listOf("实词", "名句默写"),
            mDifficulty = listOf(1, 2),
            mMaxLevel = 2
        )
        val mWorkIds = mPayload["workIds"] as? JsonArray
        assertEquals(3, mWorkIds?.size)
        assertEquals(1, mWorkIds?.get(0)?.jsonPrimitive?.intOrNull)
        assertEquals(2, (mPayload["qtypes"] as? JsonArray)?.size)
        assertTrue((mPayload["difficulty"] as? JsonArray)?.get(0)?.jsonPrimitive?.intOrNull == 1)
        assertEquals(2, mPayload["maxLevel"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun testModeRequestOptionalFieldsOmitted() {
        val mPayload = WsRequests.modeRequest(mRequestId = "r", mAction = "face_start_local")
        assertNull(mPayload["workIds"])
        assertNull(mPayload["guestToken"])
        assertNull(mPayload["opponentPassword"])
    }

    @Test
    fun testFaceStateDecode() {
        val mData = """
            {
              "matchId": "m-1",
              "status": "playing",
              "total": 12,
              "guestToken": "gt",
              "playerId": 9,
              "host": { "nickname": "甲", "score": 120, "answeredCount": 2, "total": 6, "finished": false,
                        "question": { "id": 1, "question": "题干", "options": ["a", "b"], "mode": "choice" } },
              "guest": { "nickname": "乙", "score": 0, "answeredCount": 0, "total": 6, "finished": false },
              "reveal": { "correct": true, "correctIndex": 0, "correctText": "a", "points": 110, "explanation": "解析" }
            }
        """.trimIndent()
        val mState = mJson.decodeFromJsonElement(FaceState.serializer(), mJson.parseToJsonElement(mData))
        assertEquals("m-1", mState.matchId)
        assertEquals("gt", mState.guestToken)
        assertEquals(9L, mState.playerId)
        assertEquals("甲", mState.host?.nickname)
        assertEquals(2, mState.host?.answeredCount)
        assertEquals(2, mState.host?.question?.options?.size)
        assertTrue(mState.reveal?.correct == true)
        assertEquals(110, mState.reveal?.points)
    }

    @Test
    fun testPracticeAnswerResultDecode() {
        val mData = """
            {
              "correct": false, "correctIndex": 2, "correctText": "人情冷暖",
              "selectedText": "世态人情", "points": 0, "score": 120, "correctCount": 2,
              "answered": 3, "total": 10, "finished": false, "explanation": "课下注释",
              "nextQuestion": { "id": 5, "question": "下一题", "options": ["x", "y"], "mode": "choice", "difficulty": 2 }
            }
        """.trimIndent()
        val mResult = mJson.decodeFromJsonElement(PracticeAnswerResult.serializer(), mJson.parseToJsonElement(mData))
        assertFalse(mResult.correct)
        assertEquals(2, mResult.correctIndex)
        assertEquals(120, mResult.score)
        assertEquals("课下注释", mResult.explanation)
        assertEquals(5L, mResult.nextQuestion?.id)
    }

    @Test
    fun testRoomSnapshotDecode() {
        val mData = """
            {
              "room": {
                "code": "AB12CD", "hostId": 3, "status": "playing",
                "config": { "maxPlayers": 4, "rounds": 8, "secondsPerQuestion": 20, "subject": "chinese" },
                "players": [
                  { "userId": 3, "nickname": "小橘子", "ready": true, "online": true, "host": true, "score": 40, "streak": 2 },
                  { "userId": 5, "nickname": "阿蓝", "ready": false, "online": true }
                ],
                "myId": 5,
                "game": {
                  "matchId": "m1", "phase": "question", "index": 3, "total": 8,
                  "deadline": 1796538442793, "secondsPerQuestion": 20,
                  "question": { "id": 1024, "index": 3, "total": 8, "qtype": "实词",
                                "question": "“世味”的意思是", "options": ["世态人情", "世间的味道", "人情冷暖", "世道艰辛"],
                                "mode": "choice", "difficulty": 2, "duration": 20 },
                  "answeredIds": [3]
                }
              }
            }
        """.trimIndent()
        val mRoot = mJson.parseToJsonElement(mData) as JsonObject
        val mRoom = mJson.decodeFromJsonElement(RoomSnapshot.serializer(), mRoot["room"]!!)
        assertEquals("AB12CD", mRoom.code)
        assertEquals("playing", mRoom.status)
        assertEquals(2, mRoom.players.size)
        assertEquals(20, mRoom.config?.secondsPerQuestion)
        assertEquals(5, mRoom.myId)
        assertEquals("question", mRoom.game?.phase)
        assertEquals(4, mRoom.game?.question?.options?.size)
        assertTrue(mRoom.game?.answeredIds?.contains(3) == true)
    }

    @Test
    fun testGameOverDecode() {
        val mData = """
            { "matchId": "m1", "standings": [
                { "rank": 1, "userId": 3, "nickname": "小橘子", "score": 1240, "correctCount": 7, "streak": 4 } ],
              "questionCount": 8, "winners": [3] }
        """.trimIndent()
        val mOver = mJson.decodeFromJsonElement(GameOverView.serializer(), mJson.parseToJsonElement(mData))
        assertEquals(1, mOver.standings.size)
        assertEquals(1240, mOver.standings[0].score)
        assertTrue(mOver.winners.contains(3))
    }

    @Test
    fun testModeResultParsing() {
        val mOk = """
            { "requestId": "r1", "ok": true, "data": { "sessionId": "s1", "questions": [], "total": 0 } }
        """.trimIndent()
        val mFail = """
            { "requestId": "r2", "ok": false, "error": "bad_room_config" }
        """.trimIndent()
        val mOkRoot = mJson.parseToJsonElement(mOk) as JsonObject
        assertEquals(true, (mOkRoot["ok"] as JsonPrimitive).booleanOrNull)
        assertEquals("s1", ((mOkRoot["data"] as JsonObject)["sessionId"] as JsonPrimitive).content)
        val mFailRoot = mJson.parseToJsonElement(mFail) as JsonObject
        assertEquals(false, (mFailRoot["ok"] as JsonPrimitive).booleanOrNull)
        assertEquals("bad_room_config", (mFailRoot["error"] as JsonPrimitive).contentOrNull)
    }

    @Test
    fun testChatMsgDecode() {
        val mData = """
            { "userId": 3, "nickname": "小橘子", "content": "大家好", "time": 1, "system": false }
        """.trimIndent()
        val mMsg = mJson.decodeFromJsonElement(ChatMsgView.serializer(), mJson.parseToJsonElement(mData))
        assertEquals("小橘子", mMsg.nickname)
        assertEquals("大家好", mMsg.content)
        assertFalse(mMsg.system)
    }

    @Test
    fun testPongServerTs() {
        val mFrame = WsFrameParser.parse(mJson, """{"type":"pong","payload":{"clientTs":100,"serverTs":250,"online":7}}""")
        assertTrue(mFrame is WsFrame.Pong)
        val mPong = mFrame as WsFrame.Pong
        assertEquals(250L, mPong.serverTs)
        assertEquals(7, mPong.online)
    }
}
