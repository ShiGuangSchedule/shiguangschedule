package com.xingheyuzhuan.shiguangschedule.data.api.network

import com.xingheyuzhuan.shiguangschedule.data.di.PlatformEnvironment
import com.xingheyuzhuan.shiguangschedule.tool.ExternalFileManager
import io.ktor.server.routing.Routing
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import shiguang.browser_extension_bridge.AppEnvironment
import shiguang.browser_extension_bridge.AppToExtensionMethod
import shiguang.browser_extension_bridge.CourseTableResult
import shiguang.browser_extension_bridge.ExecuteAdapterCommand
import shiguang.browser_extension_bridge.ExtensionEnvironment
import shiguang.browser_extension_bridge.ExtensionToAppMethod
import shiguang.browser_extension_bridge.LogReport

@Single
class BrowserExtensionHandler(
    private val networkEngine: NetworkEngine,
    @Named("AppVersionName") private val appVersionName: String,
    val extensionPath: String = EXTENSION_PATH
) {
    companion object {
        const val EXTENSION_PATH = "/shiguang-bridge"

        // method 名称，由 proto 枚举定义
        private val METHOD_SYNC_APP_ENVIRONMENT = AppToExtensionMethod.SYNC_APP_ENVIRONMENT.name.lowercase()
        private val METHOD_EXECUTE_ADAPTER = AppToExtensionMethod.EXECUTE_ADAPTER.name.lowercase()
        private val METHOD_COURSE_TABLE_RESULT = ExtensionToAppMethod.COURSE_TABLE_RESULT.name.lowercase()
        private val METHOD_REPORT_LOG = ExtensionToAppMethod.REPORT_LOG.name.lowercase()
        private val METHOD_SYNC_EXTENSION_ENVIRONMENT = ExtensionToAppMethod.SYNC_EXTENSION_ENVIRONMENT.name.lowercase()
    }

    private val jsonConfig = Json { ignoreUnknownKeys = true }

    @Volatile
    private var expectedApiKey: String = ""

    fun updateExpectedApiKey(apiKey: String) {
        expectedApiKey = apiKey
    }

    private fun isAuthorized(apiKey: String?): Boolean =
        expectedApiKey.isNotBlank() && apiKey == expectedApiKey

    fun registerRoute(routing: Routing) {
        with(routing) {
            webSocket(extensionPath) {
                if (!isAuthorized(call.request.queryParameters["apiKey"])) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized: Invalid API Key"))
                    return@webSocket
                }

                networkEngine.registerSession(extensionPath, this)
                sendEnvironmentToSingleSession(this)

                try {
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            handleIncomingMessage(frame.readText())
                        }
                    }
                } finally {
                    networkEngine.unregisterSession(extensionPath, this)
                }
            }
        }
    }

    private fun buildAppEnvironmentNotification(): RpcNotification {
        val payload = ProtoCodec.encode(
            AppEnvironment(appVersionName, PlatformEnvironment.currentPlatform.name),
            AppEnvironment.ADAPTER
        )
        return rpcNotification(METHOD_SYNC_APP_ENVIRONMENT, payload)
    }

    private suspend fun sendEnvironmentToSingleSession(session: DefaultWebSocketSession) {
        networkEngine.sendToSession(session, buildAppEnvironmentNotification())
    }

    fun connectedExtensionCount(): Int = networkEngine.activeSessionCount(extensionPath)

    suspend fun dispatchExecuteCommand(
        targetUrl: String?,
        adapterCode: String,
        adapterName: String = "",
        maintainer: String = ""
    ) {
        val payload = ProtoCodec.encode(
            ExecuteAdapterCommand(
                target_url = targetUrl ?: "",
                adapter_code = adapterCode,
                adapter_name = adapterName,
                maintainer = maintainer
            ),
            ExecuteAdapterCommand.ADAPTER
        )
        networkEngine.broadcastToPath(extensionPath, rpcNotification(METHOD_EXECUTE_ADAPTER, payload))
    }

    suspend fun dispatchAppEnvironment() {
        networkEngine.broadcastToPath(extensionPath, buildAppEnvironmentNotification())
    }

    private fun handleIncomingMessage(text: String) {
        runCatching {
            val notification = jsonConfig.decodeFromString<RpcNotification>(text)
            if (notification.jsonrpc != "2.0") return

            val payload = notification.params?.payload
                ?: run {
                    println("[RPC] 收到无 payload 的通知 -> ${notification.method}")
                    return
                }

            when (notification.method) {
                METHOD_COURSE_TABLE_RESULT -> {
                    val result = ProtoCodec.decode(payload, CourseTableResult.ADAPTER)
                    ExternalFileManager.onFileReceived("BrowserImport.json", result.json.encodeToByteArray())
                    println("[课表导入]: 已成功将课表数据投递")
                }

                METHOD_REPORT_LOG -> {
                    val report = ProtoCodec.decode(payload, LogReport.ADAPTER)
                    println("[浏览器插件日志]: ${report.content}")
                }

                METHOD_SYNC_EXTENSION_ENVIRONMENT -> {
                    val env = ProtoCodec.decode(payload, ExtensionEnvironment.ADAPTER)
                    println("[浏览器插件环境同步]: $env")
                }

                else -> println("[RPC] 未处理的方法 -> ${notification.method}")
            }
        }.onFailure {
            println("[RPC] 消息处理异常")
            it.printStackTrace()
        }
    }
}
