package com.xingheyuzhuan.shiguangschedule.data.api.caldav

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.xingheyuzhuan.shiguangschedule.tool.SecureCrypto

/** CalDAV 连接配置。 */
data class CalDavConfig(
    val url: String = "",
    val username: String = "",
    val password: String = "",
) {
    companion object {
        val URL = stringPreferencesKey("caldav_url")
        val USERNAME = stringPreferencesKey("caldav_username")
        val ENCRYPTED_PASSWORD = stringPreferencesKey("caldav_encrypted_pwd")
        val CRYPTO_IV = stringPreferencesKey("caldav_crypto_iv")

        /**
         * 从 DataStore 偏好设置还原 CalDAV 配置。
         * 密码以加密形式存储，解密后填入；缺失或解密失败时对应字段为空字符串。
         */
        fun fromPreferences(prefs: Preferences, crypto: SecureCrypto): CalDavConfig {
            val encrypted = prefs[ENCRYPTED_PASSWORD]
            val iv = prefs[CRYPTO_IV]
            val password = if (!encrypted.isNullOrBlank() && !iv.isNullOrBlank()) {
                crypto.decrypt(encrypted, iv) ?: ""
            } else {
                ""
            }
            return CalDavConfig(
                url = prefs[URL] ?: "",
                username = prefs[USERNAME] ?: "",
                password = password
            )
        }
    }
}
