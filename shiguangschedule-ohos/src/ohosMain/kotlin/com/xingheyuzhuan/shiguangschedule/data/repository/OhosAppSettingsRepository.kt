package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.preferences.core.edit
import com.xingheyuzhuan.shiguangschedule.data.di.OhosAppSettingsDataStore
import com.xingheyuzhuan.shiguangschedule.data.model.OhosAppSettingsModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/**
 * OHOS 平台专属配置仓库
 */
@Single
class OhosAppSettingsRepository(
    @Named("OhosAppSettings") private val ohosAppSettingsDataStore: OhosAppSettingsDataStore
) {
    private val dataStore get() = ohosAppSettingsDataStore.dataStore

    /**
     * 设置数据流
     */
    fun getSettings(): Flow<OhosAppSettingsModel> {
        return dataStore.data.map { prefs ->
            OhosAppSettingsModel.fromPreferences(prefs)
        }
    }

    /**
     * 更新设置
     */
    suspend fun updateSettings(transform: (OhosAppSettingsModel) -> OhosAppSettingsModel) {
        dataStore.edit { prefs ->
            val updated = transform(OhosAppSettingsModel.fromPreferences(prefs))
            prefs[OhosAppSettingsModel.KEY_LANGUAGE_TAG] = updated.languageTag
        }
    }
}
