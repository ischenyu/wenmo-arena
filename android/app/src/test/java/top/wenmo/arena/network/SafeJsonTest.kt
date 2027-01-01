package top.wenmo.arena.network

import kotlinx.serialization.builtins.serializer
import top.wenmo.arena.network.SafeJson.arr
import top.wenmo.arena.network.SafeJson.bool
import top.wenmo.arena.network.SafeJson.long
import top.wenmo.arena.network.SafeJson.obj
import top.wenmo.arena.network.SafeJson.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 下行消息安全解码测试：JsonNull / 类型不匹配不得抛异常 */
class SafeJsonTest {

    private val mJson = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun testRoomNullDoesNotThrow() {
        // 复现崩溃现场：{"room": null}
        val mPayload = mJson.parseToJsonElement("""{"room":null}""") as JsonObject
        val mElement = mPayload["room"]
        assertTrue(mElement is JsonNull)
        assertNull(SafeJson.decodeObject(mJson, RoomSnapshot.serializer(), mElement))
        assertNull(mPayload.obj("room"))
    }

    @Test
    fun testRoomObjectDecodes() {
        val mPayload = mJson.parseToJsonElement(
            """{"room":{"code":"ABC123","hostId":2,"status":"waiting","myId":5,
               "config":{"maxPlayers":4,"rounds":8,"secondsPerQuestion":20,"mode":"standard"},
               "players":[{"userId":2,"nickname":"甲","avatar":"/uploads/avatars/a.png","host":true}]}}"""
        ) as JsonObject
        val mRoom = SafeJson.decodeObject(mJson, RoomSnapshot.serializer(), mPayload.obj("room"))
        assertNotNull(mRoom)
        assertEquals("ABC123", mRoom!!.code)
        assertEquals(5, mRoom.myId)
        assertEquals(4, mRoom.config?.maxPlayers)
        assertEquals(1, mRoom.players.size)
        assertEquals("/uploads/avatars/a.png", mRoom.players.first().avatar)
    }

    @Test
    fun testWrongTypeReturnsNullInsteadOfCrash() {
        val mPayload = mJson.parseToJsonElement("""{"room":"oops","rooms":123,"game":[]}""") as JsonObject
        assertNull(SafeJson.decodeObject(mJson, RoomSnapshot.serializer(), mPayload["room"]))
        assertTrue(SafeJson.decodeList(mJson, RoomSummary.serializer(), mPayload["rooms"]).isEmpty())
        assertNull(SafeJson.decodeObject(mJson, GameView.serializer(), mPayload["game"]))
    }

    @Test
    fun testRoomStateNullPayloadAccessorsAreSafe() {
        val mNull: JsonObject? = null
        assertNull(mNull.obj("room"))
        assertNull(mNull.arr("players"))
        assertNull(mNull.str("code"))
        assertNull(mNull.long("serverNow"))
        assertNull(mNull.bool("accepted"))
    }

    @Test
    fun testPrimitiveAccessors() {
        val mObj = buildJsonObject {
            put("code", JsonPrimitive("AB12"))
            put("serverNow", JsonPrimitive(1790000000000L))
            put("accepted", JsonPrimitive(false))
            put("nested", JsonPrimitive("x"))
        }
        assertEquals("AB12", mObj.str("code"))
        assertEquals(1790000000000L, mObj.long("serverNow"))
        assertFalse(mObj.bool("accepted") ?: true)
        assertNull(mObj.obj("nested"))
    }

    @Test
    fun testDecodeListSkipsNonArray() {
        assertEquals(
            emptyList<Int>(),
            SafeJson.decodeList(mJson, Int.serializer(), JsonNull)
        )
        val mArr = mJson.parseToJsonElement("[1,2,3]")
        assertEquals(
            listOf(1, 2, 3),
            SafeJson.decodeList(mJson, Int.serializer(), mArr)
        )
    }
}
