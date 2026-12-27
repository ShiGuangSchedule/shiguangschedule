package com.xingheyuzhuan.shiguangschedule.tool

import ohos_ffi.packEntriesToZip

actual object ZipUtils {
    actual suspend fun createZip(entries: Map<String, ByteArray>): ByteArray {
        return packEntriesToZip(entries.keys.toList(), entries.values.toList())
    }
}