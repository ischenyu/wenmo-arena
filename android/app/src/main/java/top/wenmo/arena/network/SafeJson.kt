package top.wenmo.arena.network

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * 安全 JSON 读取工具：服务端在离开房间等场景会推送 {"room": null}，
 * 直接 decodeFromJsonElement 会把 JsonNull 交给对象反序列化器并直接崩溃。
 * 所有下行解码统一走这里，类型不匹配或字段缺失时返回 null / 空列表。
 */
object SafeJson {

    /** 取对象字段：仅当值确实是 JsonObject 时返回，JsonNull / 其他类型返回 null */
    fun JsonObject?.obj(mKey: String): JsonObject? = this?.get(mKey) as? JsonObject

    /** 取数组字段：仅当值确实是 JsonArray 时返回 */
    fun JsonObject?.arr(mKey: String): JsonArray? = this?.get(mKey) as? JsonArray

    /** 取字符串字段 */
    fun JsonObject?.str(mKey: String): String? {
        val mValue = this?.get(mKey) as? JsonPrimitive ?: return null
        return if (mValue.isString) mValue.content else null
    }

    /** 取整数字段 */
    fun JsonObject?.long(mKey: String): Long? = (this?.get(mKey) as? JsonPrimitive)?.longOrNull

    /** 取布尔字段（支持 true/false 与字符串形式） */
    fun JsonObject?.bool(mKey: String): Boolean? {
        val mValue = this?.get(mKey) as? JsonPrimitive ?: return null
        return mValue.booleanOrNull ?: mValue.content.toBooleanStrictOrNull()
    }

    /** 是否为显式 null */
    fun JsonElement?.isJsonNull(): Boolean = this == null || this is JsonNull

    /** 安全解码单个对象：元素不是 JsonObject 或解码失败返回 null */
    fun <T> decodeObject(
        mJson: Json,
        mSerializer: KSerializer<T>,
        mElement: JsonElement?
    ): T? {
        if (mElement !is JsonObject) return null
        return runCatching { mJson.decodeFromJsonElement(mSerializer, mElement) }.getOrNull()
    }

    /** 安全解码对象列表：元素不是 JsonArray 时返回空列表，单条失败时跳过 */
    fun <T> decodeList(
        mJson: Json,
        mSerializer: KSerializer<T>,
        mElement: JsonElement?
    ): List<T> {
        if (mElement !is JsonArray) return emptyList()
        return runCatching {
            mJson.decodeFromJsonElement(ListSerializer(mSerializer), mElement)
        }.getOrElse { emptyList() }
    }
}
