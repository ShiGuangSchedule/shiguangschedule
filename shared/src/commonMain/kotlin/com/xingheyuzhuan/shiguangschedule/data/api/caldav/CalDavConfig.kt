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

        fun fromPreferences(prefs: Preferences, crypto: SecureCrypto): CalDavConfig? {
            val url = prefs[URL]
            val username = prefs[USERNAME]
            val encrypted = prefs[ENCRYPTED_PASSWORD]
            val iv = prefs[CRYPTO_IV]
            if (url.isNullOrBlank() || username.isNullOrBlank() ||
                encrypted.isNullOrBlank() || iv.isNullOrBlank()
            ) return null
            val password = crypto.decrypt(encrypted, iv) ?: return null
            return CalDavConfig(url = url, username = username, password = password)
        }
    }
}
