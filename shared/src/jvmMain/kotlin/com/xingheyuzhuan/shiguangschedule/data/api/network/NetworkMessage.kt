package com.xingheyuzhuan.shiguangschedule.data.api.network

import com.squareup.wire.ProtoAdapter
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64

/**
 * JSON-RPC 2.0 通知信封。
 * method 为动作名，params.payload 为 protobuf 数据的 base64 文本。
 */
@Serializable
data class RpcNotification(
    @EncodeDefault val jsonrpc: String = "2.0",
    val method: String,
    val params: RpcParams? = null
)

/** 通知参数，payload 为 protobuf 二进制的 base64 文本 */
@Serializable
data class RpcParams(
    val payload: String? = null
)

/** 构造携带 payload 的通知 */
fun rpcNotification(method: String, payloadBase64: String): RpcNotification =
    RpcNotification(method = method, params = RpcParams(payload = payloadBase64))

/** protobuf 消息与 base64 文本的互转 */
object ProtoCodec {
    fun <T> encode(message: T, adapter: ProtoAdapter<T>): String =
        Base64.encode(adapter.encode(message))

    fun <T> decode(payload: String, adapter: ProtoAdapter<T>): T =
        adapter.decode(Base64.decode(payload))
}
