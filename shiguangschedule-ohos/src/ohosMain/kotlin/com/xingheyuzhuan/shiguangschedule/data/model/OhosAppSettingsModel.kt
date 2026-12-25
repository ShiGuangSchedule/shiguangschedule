package com.xingheyuzhuan.shiguangschedule.data.model

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * OHOS 平台专属应用设置
 */
data class OhosAppSettingsModel(
    /** 语言标签，空字符串表示跟随系统 */
    val languageTag: String = ""
) {
    companion object {
        val KEY_LANGUAGE_TAG = stringPreferencesKey("app_language_tag")

        /**
         * 从 Preferences 解析模型
         */
        fun fromPreferences(prefs: Preferences): OhosAppSettingsModel {
            val defaultModel = OhosAppSettingsModel()
            return OhosAppSettingsModel(
                languageTag = prefs[KEY_LANGUAGE_TAG] ?: defaultModel.languageTag
            )
        }
    }
}
