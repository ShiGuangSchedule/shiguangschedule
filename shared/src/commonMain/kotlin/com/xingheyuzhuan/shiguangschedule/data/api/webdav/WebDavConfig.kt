package com.xingheyuzhuan.shiguangschedule.data.api.webdav

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.xingheyuzhuan.shiguangschedule.tool.SecureCrypto

/** WebDAV 基础认证及路径配置 */
data class WebDavConfig(
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val rootPath: String = DEFAULT_ROOT_PATH,
) {
    companion object {
        const val DEFAULT_ROOT_PATH = "ShiguangSchedule"

        val BASE_URL = stringPreferencesKey("webdav_base_url")
        val USERNAME = stringPreferencesKey("webdav_username")
        val ROOT_PATH = stringPreferencesKey("webdav_root_path")
        val ENCRYPTED_PASSWORD = stringPreferencesKey("webdav_encrypted_pwd")
        val CRYPTO_IV = stringPreferencesKey("webdav_crypto_iv")

        /**
         * 从 DataStore 偏好设置还原 WebDAV 配置。
         * 密码以加密形式存储，解密后填入；缺失或解密失败时对应字段为空字符串，
         * 云端路径缺失时取默认路径。
         */
        fun fromPreferences(prefs: Preferences, crypto: SecureCrypto): WebDavConfig {
            val encrypted = prefs[ENCRYPTED_PASSWORD]
            val iv = prefs[CRYPTO_IV]
            val password = if (!encrypted.isNullOrBlank() && !iv.isNullOrBlank()) {
                crypto.decrypt(encrypted, iv) ?: ""
            } else {
                ""
            }
            return WebDavConfig(
                baseUrl = prefs[BASE_URL] ?: "",
                username = prefs[USERNAME] ?: "",
                password = password,
                rootPath = prefs[ROOT_PATH] ?: DEFAULT_ROOT_PATH,
            )
        }
    }
}
