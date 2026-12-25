package com.xingheyuzhuan.shiguangschedule.tool

import org.koin.core.annotation.Single

@Single
actual class SecureCrypto actual constructor() {
    actual fun encrypt(data: String): CryptoResult? {
        TODO("Not yet implemented")
    }

    actual fun decrypt(encryptedData: String, ivString: String): String? {
        TODO("Not yet implemented")
    }
}