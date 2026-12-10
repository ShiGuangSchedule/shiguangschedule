package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CalDavConfig
import com.xingheyuzhuan.shiguangschedule.data.api.webdav.WebDavClient
import com.xingheyuzhuan.shiguangschedule.data.api.webdav.WebDavConfig
import com.xingheyuzhuan.shiguangschedule.tool.SecureCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/** 全局 API 配置持久化中心仓库（KMP 共享层）。 */
@Single
class ApiConfigRepository(
    @Named("ApiConfig") private val dataStore: DataStore<Preferences>,
    private val secureCrypto: SecureCrypto
) {
    // WebDAV 备份配置

    val webDavConfigFlow: Flow<WebDavConfig?> = dataStore.data.map { prefs ->
        WebDavConfig.fromPreferences(prefs, secureCrypto)
    }

    /** 更新 WebDAV 配置：将对象解构并原子化地写入 DataStore。 */
    suspend fun saveWebDavConfig(config: WebDavConfig) {
        dataStore.edit { prefs ->
            val encrypted = secureCrypto.encrypt(config.password) ?: return@edit
            prefs[WebDavConfig.BASE_URL] = config.baseUrl.trim()
            prefs[WebDavConfig.USERNAME] = config.username.trim()
            prefs[WebDavConfig.ROOT_PATH] = config.rootPath.trim()
            prefs[WebDavConfig.ENCRYPTED_PASSWORD] = encrypted.encryptedData
            prefs[WebDavConfig.CRYPTO_IV] = encrypted.iv
        }
    }

    /** 断开 WebDAV：以空配置原子覆盖，统一走 save 入口。 */
    suspend fun clearWebDavConfig() {
        saveWebDavConfig(WebDavConfig())
    }

    suspend fun createWebDavClient(explicitConfig: WebDavConfig? = null): WebDavClient? {
        val config = explicitConfig ?: webDavConfigFlow.firstOrNull() ?: return null
        return WebDavClient(config = config)
    }

    // CalDAV 日历同步配置

    fun getCalDavConfig(): Flow<CalDavConfig?> = dataStore.data.map { prefs ->
        CalDavConfig.fromPreferences(prefs, secureCrypto)
    }

    /** 更新 CalDAV 配置：将对象解构并原子化地写入 DataStore。 */
    suspend fun saveCalDavConfig(config: CalDavConfig) {
        dataStore.edit { prefs ->
            val encrypted = secureCrypto.encrypt(config.password) ?: return@edit
            prefs[CalDavConfig.URL] = config.url.trim()
            prefs[CalDavConfig.USERNAME] = config.username.trim()
            prefs[CalDavConfig.ENCRYPTED_PASSWORD] = encrypted.encryptedData
            prefs[CalDavConfig.CRYPTO_IV] = encrypted.iv
        }
    }

    /** 清除 CalDAV：以空配置原子覆盖，统一走 save 入口。 */
    suspend fun clearCalDavConfig() {
        saveCalDavConfig(CalDavConfig())
    }

}
