package com.xingheyuzhuan.shiguangschedule.ffi

import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web.OhosWebViewEventRouter
import org.cpf.kotlin.akinterop.annotation.KNExportFunction

/** ArkTS 侧 WebView 事件回调。 */

@KNExportFunction
fun onOhosWebProgress(instanceId: String, progress: Int) {
    OhosWebViewEventRouter.get(instanceId)?.listener?.onProgress(progress)
}

@KNExportFunction
fun onOhosWebTitle(instanceId: String, title: String) {
    OhosWebViewEventRouter.get(instanceId)?.listener?.onTitle(title)
}

@KNExportFunction
fun onOhosWebJsMessage(instanceId: String, jsonMessage: String) {
    OhosWebViewEventRouter.get(instanceId)?.listener?.onJsMessage(jsonMessage)
}

@KNExportFunction
fun onOhosWebJsResult(instanceId: String, callbackId: String, result: String, isError: Boolean) {
    OhosWebViewEventRouter.get(instanceId)?.onJsResult(callbackId, result, isError)
}

@KNExportFunction
fun onOhosWebSslError(instanceId: String, url: String, sslErrorId: String) {
    OhosWebViewEventRouter.get(instanceId)?.listener?.onSslError(url, sslErrorId)
}
