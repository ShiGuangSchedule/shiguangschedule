package com.xingheyuzhuan.shiguangschedule.ffi

import org.cpf.kotlin.akinterop.annotation.KNExportFunction

/** AKInterop 占位导出，用于提前对齐官方 registerKNExports 注册流程。 */
@KNExportFunction
fun helloWorld(): String = "Hello, World!"
