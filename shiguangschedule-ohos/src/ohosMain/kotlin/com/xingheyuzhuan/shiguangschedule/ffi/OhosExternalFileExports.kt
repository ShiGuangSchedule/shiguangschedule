package com.xingheyuzhuan.shiguangschedule.ffi

import com.xingheyuzhuan.shiguangschedule.tool.ExternalFileManager
import org.cpf.kotlin.akinterop.annotation.KNExportFunction

/** 外部文件导入回调。 */
@KNExportFunction
fun onOhosExternalFileReceived(fileName: String, content: String) {
    ExternalFileManager.onFileReceived(fileName, content.encodeToByteArray())
}
