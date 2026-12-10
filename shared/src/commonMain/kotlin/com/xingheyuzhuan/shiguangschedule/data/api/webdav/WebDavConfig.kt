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

        /** 从 Preferences 还原配置；缺项或解密失败表示未配置。 */
        fun fromPreferences(prefs: Preferences, crypto: SecureCrypto): WebDavConfig? {
            val baseUrl = prefs[BASE_URL]
            val username = prefs[USERNAME]
            val encrypted = prefs[ENCRYPTED_PASSWORD]
            val iv = prefs[CRYPTO_IV]
            if (baseUrl.isNullOrBlank() || username.isNullOrBlank() ||
                encrypted.isNullOrBlank() || iv.isNullOrBlank()
            ) return null
            val password = crypto.decrypt(encrypted, iv) ?: return null
            return WebDavConfig(
                baseUrl = baseUrl,
                username = username,
                password = password,
                rootPath = prefs[ROOT_PATH] ?: DEFAULT_ROOT_PATH,
            )
        }
    }
}
