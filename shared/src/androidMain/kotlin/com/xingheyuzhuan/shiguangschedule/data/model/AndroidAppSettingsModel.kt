package com.xingheyuzhuan.shiguangschedule.data.model

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.jetbrains.compose.resources.StringResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.auto_mode_dnd
import shiguangschedule.shared.generated.resources.auto_mode_off
import shiguangschedule.shared.generated.resources.auto_mode_silent

/**
 * 上课时的自动化控制模式。
 * [OFF] 即总开关关闭，其余值表示开启并应用对应模式。
 */
enum class AutoControlMode(val value: String, val labelRes: StringResource) {
    /** 关闭自动化控制 */
    OFF("OFF", Res.string.auto_mode_off),

    /** 请勿打扰模式 */
    DND("DND", Res.string.auto_mode_dnd),

    /** 静音模式 */
    SILENT("SILENT", Res.string.auto_mode_silent);

    companion object {
        /** 根据字符串获取枚举值，匹配失败（含 null）时返回 [OFF] */
        fun fromString(value: String?): AutoControlMode =
            entries.find { it.value == value } ?: OFF
    }
}

/**
 * 自动模式偏移分钟（正数向外，负数向内）。
 *
 * @property start 开始偏移：上课开始的偏移分钟数
 * @property end 结束偏移：课程结束的偏移分钟数
 */
data class AutoModeOffset(
    val start: Int = 0,
    val end: Int = 0
)

/**
 * 自动模式状态。
 *
 * @property ringerModeBeforeSilent 自动静音前的铃声模式（AudioManager.RINGER_MODE_*），null 表示当前未处于自动静音接管状态
 * @property autoDndActive 当前勿扰是否由自动模式开启
 */
data class AutoModeState(
    val ringerModeBeforeSilent: Int? = null,
    val autoDndActive: Boolean = false,
)

/**
 * Android 平台专属应用设置业务模型。
 */
data class AndroidAppSettingsModel(
    /** 自动化控制模式（含关闭态），[AutoControlMode.OFF] 即关闭 */
    val autoControlMode: AutoControlMode = AutoControlMode.OFF,

    /**
     * 兼容穿戴设备同步通知。
     * 开启后关闭 Ongoing 通知以方便手环抓取；
     * 关闭后使用 Android 16 实时更新特性。
     */
    val compatWearableSync: Boolean = false,

    /** 自动模式时间偏移 */
    val autoModeOffset: AutoModeOffset = AutoModeOffset(),

    /** 自动模式状态 */
    val autoModeState: AutoModeState = AutoModeState()
) {
    companion object {
        val KEY_AUTO_CONTROL_MODE = stringPreferencesKey("auto_control_mode")
        val KEY_COMPAT_WEARABLE_SYNC = booleanPreferencesKey("compat_wearable_sync")
        val KEY_AUTO_MODE_START_OFFSET_MINUTES = intPreferencesKey("auto_mode_start_offset_minutes")
        val KEY_AUTO_MODE_END_OFFSET_MINUTES = intPreferencesKey("auto_mode_end_offset_minutes")
        val KEY_RINGER_MODE_BEFORE_SILENT = intPreferencesKey("ringer_mode_before_silent")
        val KEY_AUTO_DND_ACTIVE = booleanPreferencesKey("auto_dnd_active")

        /** 从 Preferences 中解析出模型，缺失键时使用默认值。 */
        fun fromPreferences(prefs: Preferences): AndroidAppSettingsModel {
            val d = AndroidAppSettingsModel()
            return AndroidAppSettingsModel(
                autoControlMode = AutoControlMode.fromString(prefs[KEY_AUTO_CONTROL_MODE]),
                compatWearableSync = prefs[KEY_COMPAT_WEARABLE_SYNC] ?: d.compatWearableSync,
                autoModeOffset = AutoModeOffset(
                    start = prefs[KEY_AUTO_MODE_START_OFFSET_MINUTES] ?: d.autoModeOffset.start,
                    end = prefs[KEY_AUTO_MODE_END_OFFSET_MINUTES] ?: d.autoModeOffset.end
                ),
                autoModeState = AutoModeState(
                    ringerModeBeforeSilent = prefs[KEY_RINGER_MODE_BEFORE_SILENT],
                    autoDndActive = prefs[KEY_AUTO_DND_ACTIVE] ?: d.autoModeState.autoDndActive
                )
            )
        }
    }
}
