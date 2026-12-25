package com.xingheyuzhuan.shiguangschedule.data.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import okio.Path
import org.koin.core.annotation.Configuration
import org.koin.core.annotation.Module
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/** OHOS 平台私有 DataStore 包装，避免泛型签名进入 K/N C 导出适配。 */
class OhosAppSettingsDataStore(val dataStore: DataStore<Preferences>)

@Module
@Configuration
@Suppress("unused")
class OhosDataStoreModule {

    /**
     * 提供 OHOS 专用的 DataStore 实例
     */
    @Single
    @Named("OhosAppSettings")
    fun provideOhosAppSettingsDataStore(
        @Named("FilesDir") filesDir: Path
    ): OhosAppSettingsDataStore {
        return OhosAppSettingsDataStore(
            PreferenceDataStoreFactory.createWithPath(
                produceFile = { filesDir / "datastore" / "ohos_app_settings.preferences_pb" }
            )
        )
    }
}
