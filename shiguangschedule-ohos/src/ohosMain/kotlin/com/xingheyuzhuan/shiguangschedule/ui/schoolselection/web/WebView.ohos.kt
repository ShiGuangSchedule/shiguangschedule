package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.ArkUIView2
import androidx.compose.ui.napi.js
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import ohos_ffi.webViewCanGoBack
import ohos_ffi.webViewDestroy
import ohos_ffi.webViewGoBack
import ohos_ffi.webViewGetUrl
import ohos_ffi.webViewLoadUrl
import ohos_ffi.webViewReload
import ohos_ffi.webViewResolveSslError
import ohos_ffi.webViewRunJavaScript
import ohos_ffi.webViewSetDesktopMode
import ohos_ffi.webViewSetDevTools
import org.koin.core.annotation.Singleton

/** OHOS WebView 平台实现。 */
@Singleton
class OhosWebViewPlatform : WebViewPlatform {

    @Composable
    override fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
        val state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(
            state = state,
            isBackEnabled = enabled,
            onBackCompleted = onBack
        )
    }

    @Composable
    override fun rememberController(): WebViewController = remember { OhosWebViewController() }

    @Composable
    override fun WebView(
        modifier: Modifier,
        url: String,
        isDesktopMode: Boolean,
        isDevToolsEnabled: Boolean,
        controller: WebViewController,
        bridgeHandler: WebBridgeHandler,
        onProgressChange: (Float) -> Unit,
        onTitleChange: (String) -> Unit,
        onSslError: (failingUrl: String, onProceed: () -> Unit, onCancel: () -> Unit) -> Unit
    ) {
        val ohosController = controller as? OhosWebViewController ?: return

        val currentOnProgressChange by rememberUpdatedState(onProgressChange)
        val currentOnTitleChange by rememberUpdatedState(onTitleChange)
        val currentOnSslError by rememberUpdatedState(onSslError)
        val currentBridgeHandler by rememberUpdatedState(bridgeHandler)

        DisposableEffect(ohosController) {
            OhosWebViewEventRouter.register(ohosController)
            ohosController.listener = object : OhosWebViewListener {
                override fun onProgress(progress: Int) {
                    currentOnProgressChange(progress / 100f)
                }

                override fun onTitle(title: String) {
                    if (title.isNotBlank() && !title.startsWith("http")) {
                        currentOnTitleChange(title)
                    }
                }

                override fun onJsMessage(jsonMessage: String) {
                    currentBridgeHandler.onMessageReceived(jsonMessage)
                }

                override fun onSslError(failingUrl: String, sslErrorId: String) {
                    currentOnSslError(
                        failingUrl,
                        { webViewResolveSslError(sslErrorId, true) },
                        { webViewResolveSslError(sslErrorId, false) }
                    )
                }
            }
            onDispose {
                ohosController.listener = null
                OhosWebViewEventRouter.unregister(ohosController.instanceId)
                ohosController.dispose()
            }
        }

        val interopParameter = remember(ohosController) {
            js {
                "instanceId"(ohosController.instanceId)
                "url"(url)
                "isDesktopMode"(isDesktopMode)
                "bridgeScript"(JS_BRIDGE_INIT)
                "desktopUserAgent"(DESKTOP_USER_AGENT)
            }
        }

        LaunchedEffect(ohosController, url, isDesktopMode, isDevToolsEnabled) {
            ohosController.sync(
                url = url,
                isDesktopMode = isDesktopMode,
                isDevToolsEnabled = isDevToolsEnabled
            )
        }

        ArkUIView2(
            name = "ShiguangWebView",
            modifier = modifier,
            parameter = interopParameter,
            interactive = true,
            stopPropagation = true,
            onRelease = {
                OhosWebViewEventRouter.unregister(ohosController.instanceId)
                ohosController.clearPendingCallbacks()
            }
        )
    }
}

/** ArkTS 事件回调。 */
internal interface OhosWebViewListener {
    fun onProgress(progress: Int)
    fun onTitle(title: String)
    fun onJsMessage(jsonMessage: String)
    fun onSslError(failingUrl: String, sslErrorId: String)
}

/** 按实例 ID 分发回调。 */
internal object OhosWebViewEventRouter {
    private val controllers = mutableMapOf<String, OhosWebViewController>()

    fun register(controller: OhosWebViewController) {
        controllers[controller.instanceId] = controller
    }

    fun unregister(instanceId: String) {
        controllers.remove(instanceId)
    }

    fun get(instanceId: String): OhosWebViewController? = controllers[instanceId]
}

/** OHOS WebViewController 实现。 */
class OhosWebViewController : WebViewController {

    val instanceId: String = nextInstanceId()

    internal var listener: OhosWebViewListener? = null

    private val jsCallbacks = mutableMapOf<String, (String?) -> Unit>()
    private var nextCallbackSeq = 0
    private var loadedUrl: String = ""

    override val currentUrl: String
        get() = runCatching { webViewGetUrl(instanceId) }.getOrDefault("")

    override fun reload() {
        webViewReload(instanceId)
    }

    override fun goBack(): Boolean = webViewGoBack(instanceId)

    override fun canGoBack(): Boolean = webViewCanGoBack(instanceId)

    override fun setDevToolsEnabled(enabled: Boolean) {
        webViewSetDevTools(enabled)
    }

    override fun executeScript(jsCode: String) {
        evaluateJavascript(jsCode, null)
    }

    override fun evaluateJavascript(script: String, callback: ((String?) -> Unit)?) {
        val id = "js_${instanceId}_${++nextCallbackSeq}"
        if (callback != null) jsCallbacks[id] = callback
        val callbackId = id
        val finalScript = if (script.contains("_shiguangBridgeInjected")) {
            script
        } else {
            """
            $JS_BRIDGE_INIT
            $script
            """.trimIndent()
        }
        webViewRunJavaScript(instanceId, finalScript, callbackId)
    }

    /** 处理 JS 执行结果。 */
    internal fun onJsResult(callbackId: String, result: String?, isError: Boolean) {
        val callback = jsCallbacks.remove(callbackId)
        callback?.invoke(if (isError) null else result)
    }

    internal fun clearPendingCallbacks() {
        jsCallbacks.clear()
    }

    /** 同步 URL、桌面模式和调试开关。 */
    internal fun sync(url: String, isDesktopMode: Boolean, isDevToolsEnabled: Boolean) {
        if (url.isNotBlank() && url != "about:blank" && url != loadedUrl) {
            loadedUrl = url
            webViewLoadUrl(instanceId, url)
        }
        webViewSetDesktopMode(instanceId, isDesktopMode, DESKTOP_USER_AGENT)
        webViewSetDevTools(isDevToolsEnabled)
    }

    internal fun dispose() {
        webViewDestroy(instanceId)
        clearPendingCallbacks()
    }

    companion object {
        private var instanceSeq = 0

        private fun nextInstanceId(): String = "ohos_webview_${++instanceSeq}"
    }
}
