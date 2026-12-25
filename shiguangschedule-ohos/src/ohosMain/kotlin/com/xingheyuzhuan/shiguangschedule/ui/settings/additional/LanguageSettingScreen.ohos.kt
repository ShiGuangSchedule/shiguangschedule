package com.xingheyuzhuan.shiguangschedule.ui.settings.additional

import androidx.compose.ui.adaptive.intl.ApplicationLocales
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import com.xingheyuzhuan.shiguangschedule.data.repository.OhosAppSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * OHOS 平台的语言配置管理器 actual 实现
 */
actual object PlatformLocaleManager : KoinComponent {

    private val appSettingsRepository: OhosAppSettingsRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var cachedLanguageTag: String = ""

    init {
        // 在初始化时安全同步读取首选项，确保 UI 渲染前本地化配置已生效
        runBlocking {
            cachedLanguageTag = appSettingsRepository.getSettings().first().languageTag
            applyLocale(cachedLanguageTag)
        }
    }

    /**
     * 应用指定的语言标签到 Compose 应用语言
     */
    private fun applyLocale(tag: String) {
        val locales = if (tag.isEmpty()) {
            LocaleList.Empty
        } else {
            LocaleList(Locale(tag))
        }
        ApplicationLocales.setApplicationLocales(locales)
    }

    actual fun setLanguageTag(tag: String) {
        cachedLanguageTag = tag
        applyLocale(tag)

        // 异步将修改持久化到 DataStore
        scope.launch {
            appSettingsRepository.updateSettings { current ->
                current.copy(languageTag = tag)
            }
        }
    }

    actual fun getCurrentLanguageTag(): String {
        return cachedLanguageTag
    }
}
