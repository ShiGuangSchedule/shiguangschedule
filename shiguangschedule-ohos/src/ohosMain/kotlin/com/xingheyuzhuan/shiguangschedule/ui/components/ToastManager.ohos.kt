package com.xingheyuzhuan.shiguangschedule.ui.components

import ohos_ffi.showToast

actual fun showPlatformToast(message: String) {
    showToast(message)
}