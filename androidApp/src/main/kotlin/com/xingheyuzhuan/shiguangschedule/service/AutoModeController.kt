package com.xingheyuzhuan.shiguangschedule.service

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.R
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode
import com.xingheyuzhuan.shiguangschedule.data.repository.AndroidAppSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * 上课自动模式控制器，统一管理勿扰与静音状态。
 */
object AutoModeController : KoinComponent {

    private const val TAG = "AutoModeController"
    private const val ZEN_CONDITION_PATH = "class_auto_dnd"

    private val mutex = Mutex()
    private val androidAppSettingsRepository: AndroidAppSettingsRepository by inject()

    private val VALID_RINGER_MODES = setOf(
        AudioManager.RINGER_MODE_SILENT,
        AudioManager.RINGER_MODE_VIBRATE,
        AudioManager.RINGER_MODE_NORMAL
    )

    /**
     * 闹钟触发：进入上课自动模式。
     */
    suspend fun enterMode(
        context: Context,
        modeType: AutoControlMode,
        preferForegroundService: Boolean = false
    ) = mutex.withLock {
        when (modeType) {
            AutoControlMode.OFF -> cleanupOnDisableLocked(context, preferForegroundService)
            AutoControlMode.DND -> {
                exitSilentLocked(context, onlyIfOwned = true, preferForegroundService = preferForegroundService)
                enableDndLocked(context)
            }
            AutoControlMode.SILENT -> {
                disableDndLocked(context, removeRule = true, onlyIfOwned = true)
                enableSilentLocked(context, preferForegroundService)
            }
        }
    }

    /**
     * 闹钟触发：下课退出自动模式。
     * 清理当前激活的自动模式并关闭本应用的勿扰规则。
     */
    suspend fun exitOnClassEnd(
        context: Context,
        configuredMode: AutoControlMode,
        preferForegroundService: Boolean = false
    ) = mutex.withLock {
        val activeMode = getActiveMode(context)
        val shouldRemoveDndRule = configuredMode != AutoControlMode.DND

        // 先关闭本应用的勿扰规则
        val dndOnlyIfOwned = Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                configuredMode != AutoControlMode.DND
        disableDndLocked(
            context = context,
            removeRule = shouldRemoveDndRule,
            onlyIfOwned = dndOnlyIfOwned
        )

        // 当前激活过静音或配置为静音模式时，恢复铃声模式
        val shouldExitSilent = activeMode == AutoControlMode.SILENT.value ||
                configuredMode == AutoControlMode.SILENT
        if (shouldExitSilent) {
            exitSilentLocked(
                context = context,
                onlyIfOwned = activeMode != null && activeMode != AutoControlMode.SILENT.value,
                preferForegroundService = preferForegroundService
            )
        }
    }

    /**
     * 关闭自动模式：退出当前模式并移除勿扰规则。
     */
    suspend fun cleanupOnDisable(
        context: Context,
        preferForegroundService: Boolean = false
    ) = mutex.withLock {
        cleanupOnDisableLocked(context, preferForegroundService)
    }

    /**
     * 根据课表状态校准当前自动模式。
     *
     * @param configuredMode 配置的自动模式
     * @param shouldBeModeOn 当前是否应处于上课自动模式
     */
    suspend fun reconcileState(
        context: Context,
        configuredMode: AutoControlMode,
        shouldBeModeOn: Boolean
    ) = mutex.withLock {
        when (configuredMode) {
            AutoControlMode.OFF -> {
                cleanupOnDisableLocked(context, preferForegroundService = false)
            }
            AutoControlMode.DND -> {
                exitSilentLocked(context, onlyIfOwned = true, preferForegroundService = false)
                if (shouldBeModeOn) {
                    if (getActiveMode(context) != AutoControlMode.DND.value) {
                        enableDndLocked(context)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        cleanupLegacyImplicitRuleLocked(context)
                    }
                } else {
                    disableDndLocked(context, removeRule = false, onlyIfOwned = true)
                }
            }
            AutoControlMode.SILENT -> {
                // 切换到静音模式时移除勿扰规则
                disableDndLocked(context, removeRule = true, onlyIfOwned = true)
                if (shouldBeModeOn) {
                    if (getActiveMode(context) != AutoControlMode.SILENT.value) {
                        enableSilentLocked(context, preferForegroundService = false)
                    }
                } else {
                    exitSilentLocked(context, onlyIfOwned = true, preferForegroundService = false)
                }
            }
        }
    }

    private suspend fun cleanupOnDisableLocked(context: Context, preferForegroundService: Boolean) {
        disableDndLocked(context, removeRule = true, onlyIfOwned = true)
        exitSilentLocked(context, onlyIfOwned = true, preferForegroundService = preferForegroundService)
    }

    private suspend fun enableDndLocked(context: Context) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "未授予勿扰模式权限，跳过开启勿扰")
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                enableDndViaAutomaticRule(context, nm)
                cleanupLegacyImplicitRuleLocked(context)
            } else {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
            setAutoDndActive(true)
            Log.i(TAG, "已开启上课勿扰模式")
        } catch (e: Exception) {
            Log.e(TAG, "开启上课勿扰模式失败", e)
        }
    }

    private suspend fun disableDndLocked(
        context: Context,
        removeRule: Boolean,
        onlyIfOwned: Boolean
    ) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            clearAutoDndActiveIfNeeded()
            return
        }

        try {
            val wasOwned = isDndActive(context, nm)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                disableDndViaAutomaticRule(context, nm, removeRule)
                cleanupLegacyImplicitRuleLocked(context)
            } else {
                if (!onlyIfOwned || wasOwned) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
            }
            clearAutoDndActiveIfNeeded()
            Log.i(TAG, "已关闭上课勿扰模式 (removeRule=$removeRule)")
        } catch (e: Exception) {
            Log.e(TAG, "关闭上课勿扰模式失败", e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun enableDndViaAutomaticRule(context: Context, nm: NotificationManager) {
        val conditionId = getZenConditionId(context)
        val ruleId = findOrCreateExplicitZenRuleId(context, nm, conditionId) ?: run {
            Log.w(TAG, "创建显式 AutomaticZenRule 失败，回退至 setInterruptionFilter")
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            return
        }

        val condition = Condition(
            conditionId,
            context.getString(R.string.auto_mode_zen_rule_active_summary),
            Condition.STATE_TRUE
        )
        nm.setAutomaticZenRuleState(ruleId, condition)
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun disableDndViaAutomaticRule(
        context: Context,
        nm: NotificationManager,
        removeRule: Boolean
    ) {
        val conditionId = getZenConditionId(context)
        val implicitId = getImplicitZenRuleId(context)
        val rules = runCatching { nm.automaticZenRules }.getOrDefault(emptyMap())

        val matchingIds = rules.entries
            .filter { (id, rule) -> id != implicitId && rule.conditionId == conditionId }
            .map { it.key }
            .toMutableSet()

        val inactiveSummary = context.getString(R.string.auto_mode_zen_rule_inactive_summary)
        for (ruleId in matchingIds) {
            val ruleCondId = rules[ruleId]?.conditionId ?: conditionId
            // 先将规则置为非激活状态
            runCatching {
                nm.setAutomaticZenRuleState(
                    ruleId,
                    Condition(ruleCondId, inactiveSummary, Condition.STATE_FALSE)
                )
            }.onFailure { e ->
                Log.w(TAG, "重置勿扰规则状态为 STATE_FALSE 失败: $ruleId", e)
            }

            if (removeRule) {
                val removed = runCatching { nm.removeAutomaticZenRule(ruleId) }.getOrDefault(false)
                Log.d(TAG, "移除显式勿扰规则 $ruleId: $removed")
            }
        }

    }

    /**
     * 清理旧版遗留的 implicit_<packageName> 勿扰规则。
     */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun cleanupLegacyImplicitRuleLocked(context: Context) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) return

        val implicitId = getImplicitZenRuleId(context)
        val rules = runCatching { nm.automaticZenRules }.getOrDefault(emptyMap())
        if (!rules.containsKey(implicitId)) return

        Log.i(TAG, "检测到旧版隐式勿扰规则 $implicitId，正在停用并彻底移除...")
        // 先尝试通过旧接口将其 state 置为 STATE_FALSE（API 35+ 上仅影响本应用的 implicit 规则）
        runCatching {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        }.onFailure { e ->
            Log.w(TAG, "停用旧版隐式勿扰规则失败", e)
        }
        val removed = runCatching {
            nm.removeAutomaticZenRule(implicitId)
        }.onFailure { e ->
            Log.w(TAG, "移除旧版隐式勿扰规则失败", e)
        }.getOrDefault(false)
        Log.i(TAG, "旧版隐式勿扰规则 $implicitId 移除结果: $removed")
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun findOrCreateExplicitZenRuleId(
        context: Context,
        nm: NotificationManager,
        conditionId: Uri
    ): String? {
        val implicitId = getImplicitZenRuleId(context)
        val rules = runCatching { nm.automaticZenRules }.getOrDefault(emptyMap())

        val existingEntry = rules.entries.firstOrNull { (id, rule) ->
            id != implicitId && rule.conditionId == conditionId
        }
        if (existingEntry != null) {
            return existingEntry.key
        }

        val rule = AutomaticZenRule.Builder(
            context.getString(R.string.auto_mode_zen_rule_name),
            conditionId
        )
            .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
            .setType(AutomaticZenRule.TYPE_SCHEDULE_TIME)
            .setTriggerDescription(context.getString(R.string.auto_mode_zen_rule_trigger_desc))
            .setManualInvocationAllowed(false)
            .setEnabled(true)
            .apply {
                buildZenPolicyFromSystem(nm)?.let { setZenPolicy(it) }
            }
            .build()

        val newId = runCatching { nm.addAutomaticZenRule(rule) }
            .onFailure { e -> Log.e(TAG, "addAutomaticZenRule 异常", e) }
            .getOrNull()
        if (!newId.isNullOrEmpty()) {
            Log.i(TAG, "已创建显式上课勿扰规则: $newId")
        }
        return newId
    }

    /**
     * 将系统当前的勿扰例外策略转换为 [ZenPolicy]，使显式规则继承用户在系统设置中配置的白名单（如重复来电、星标联系人等）。
     */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun buildZenPolicyFromSystem(nm: NotificationManager): ZenPolicy? {
        val policy = runCatching { nm.notificationPolicy }.getOrNull() ?: return null
        val cats = policy.priorityCategories
        val effects = policy.suppressedVisualEffects

        val callSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS) != 0) {
            mapPrioritySenders(policy.priorityCallSenders)
        } else {
            ZenPolicy.PEOPLE_TYPE_NONE
        }

        val messageSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES) != 0) {
            mapPrioritySenders(policy.priorityMessageSenders)
        } else {
            ZenPolicy.PEOPLE_TYPE_NONE
        }

        val conversationSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_CONVERSATIONS) != 0) {
            when (policy.priorityConversationSenders) {
                NotificationManager.Policy.CONVERSATION_SENDERS_ANYONE -> ZenPolicy.CONVERSATION_SENDERS_ANYONE
                NotificationManager.Policy.CONVERSATION_SENDERS_IMPORTANT -> ZenPolicy.CONVERSATION_SENDERS_IMPORTANT
                else -> ZenPolicy.CONVERSATION_SENDERS_NONE
            }
        } else {
            ZenPolicy.CONVERSATION_SENDERS_NONE
        }

        return ZenPolicy.Builder()
            .allowAlarms((cats and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS) != 0)
            .allowMedia((cats and NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA) != 0)
            .allowSystem((cats and NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM) != 0)
            .allowReminders((cats and NotificationManager.Policy.PRIORITY_CATEGORY_REMINDERS) != 0)
            .allowEvents((cats and NotificationManager.Policy.PRIORITY_CATEGORY_EVENTS) != 0)
            .allowRepeatCallers((cats and NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS) != 0)
            .allowCalls(callSenders)
            .allowMessages(messageSenders)
            .allowConversations(conversationSenders)
            .allowPriorityChannels(true)
            .showFullScreenIntent((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT) == 0)
            .showLights((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS) == 0)
            .showPeeking((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK) == 0)
            .showStatusBarIcons((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR) == 0)
            .showBadges((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE) == 0)
            .showInAmbientDisplay((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT) == 0)
            .showInNotificationList((effects and NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST) == 0)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mapPrioritySenders(senders: Int): Int = when (senders) {
        NotificationManager.Policy.PRIORITY_SENDERS_ANY -> ZenPolicy.PEOPLE_TYPE_ANYONE
        NotificationManager.Policy.PRIORITY_SENDERS_CONTACTS -> ZenPolicy.PEOPLE_TYPE_CONTACTS
        NotificationManager.Policy.PRIORITY_SENDERS_STARRED -> ZenPolicy.PEOPLE_TYPE_STARRED
        else -> ZenPolicy.PEOPLE_TYPE_NONE
    }

    private suspend fun enableSilentLocked(context: Context, preferForegroundService: Boolean) {
        val audioManager = context.getSystemService<AudioManager>() ?: return
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "未授予勿扰模式权限，跳过开启静音")
            return
        }

        val currentRinger = audioManager.ringerMode
        val savedRingerMode = getSavedRingerMode()
        val wasAlreadySilentOwned = savedRingerMode != null

        if (currentRinger == AudioManager.RINGER_MODE_SILENT) {
            if (!wasAlreadySilentOwned) {
                saveRingerModeBeforeSilent(currentRinger)
            }
            Log.d(TAG, "设备已处于静音模式，无需重复切换")
            return
        }

        val applied = applyRingerMode(
            context = context,
            audioManager = audioManager,
            targetMode = AudioManager.RINGER_MODE_SILENT,
            preferForegroundService = preferForegroundService
        )
        if (applied) {
            if (!wasAlreadySilentOwned) {
                saveRingerModeBeforeSilent(currentRinger)
            }
        } else {
            Log.w(TAG, "未能将设备切换至静音模式（可能受后台音频策略限制）")
        }
    }

    private suspend fun exitSilentLocked(
        context: Context,
        onlyIfOwned: Boolean,
        preferForegroundService: Boolean
    ) {
        val savedRingerMode = getSavedRingerMode()
        val wasOwned = savedRingerMode != null
        if (onlyIfOwned && !wasOwned) return

        val restoreMode = savedRingerMode?.takeIf { it in VALID_RINGER_MODES }
            ?: AudioManager.RINGER_MODE_NORMAL

        val audioManager = context.getSystemService<AudioManager>()
        val nm = context.getSystemService<NotificationManager>()
        if (audioManager == null || nm == null || !nm.isNotificationPolicyAccessGranted) {
            if (wasOwned) {
                saveRingerModeBeforeSilent(null)
            }
            return
        }

        val currentRinger = audioManager.ringerMode
        // 仅在设备当前仍为静音且与静音前模式不同时恢复
        val appliedOrNotNeeded = if (currentRinger == AudioManager.RINGER_MODE_SILENT && restoreMode != AudioManager.RINGER_MODE_SILENT) {
            applyRingerMode(
                context = context,
                audioManager = audioManager,
                targetMode = restoreMode,
                preferForegroundService = preferForegroundService
            )
        } else {
            Log.d(TAG, "跳过静音恢复：current=$currentRinger, restore=$restoreMode")
            true
        }

        if (wasOwned && (appliedOrNotNeeded || preferForegroundService)) {
            saveRingerModeBeforeSilent(null)
        }
    }

    /**
     * 执行铃声模式切换。
     * 后台场景优先通过瞬时前台服务执行；否则先尝试直接切换，失败后再通过前台服务重试。
     */
    private fun applyRingerMode(
        context: Context,
        audioManager: AudioManager,
        targetMode: Int,
        preferForegroundService: Boolean
    ): Boolean {
        val isAndroid17Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
        var fgsAttempted = false

        if (isAndroid17Plus && preferForegroundService) {
            fgsAttempted = true
            if (startRingerModeForegroundService(context, targetMode)) {
                return true
            }
        }

        val directSuccess = runCatching {
            if (targetMode == AudioManager.RINGER_MODE_SILENT &&
                audioManager.ringerMode == AudioManager.RINGER_MODE_VIBRATE
            ) {
                audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            }
            audioManager.ringerMode = targetMode
            audioManager.ringerMode == targetMode
        }.onFailure { e ->
            Log.e(TAG, "直接切换铃声模式失败: target=$targetMode", e)
        }.getOrDefault(false)

        if (directSuccess) {
            Log.i(TAG, "已直接切换铃声模式至: $targetMode")
            return true
        }

        // 直接切换失败时，通过瞬时前台服务重试
        if (!fgsAttempted && (isAndroid17Plus || preferForegroundService)) {
            return startRingerModeForegroundService(context, targetMode)
        }
        return false
    }

    private fun startRingerModeForegroundService(context: Context, targetMode: Int): Boolean {
        return try {
            val serviceIntent = AutoModeControlService.createRingerModeIntent(context, targetMode)
            ContextCompat.startForegroundService(context, serviceIntent)
            Log.i(TAG, "已启动瞬时前台服务切换铃声模式至: $targetMode")
            true
        } catch (e: Exception) {
            Log.w(TAG, "无法启动瞬时前台服务切换铃声模式: target=$targetMode", e)
            false
        }
    }

    private fun getZenConditionId(context: Context): Uri =
        "condition://${context.packageName}/$ZEN_CONDITION_PATH".toUri()

    private fun getImplicitZenRuleId(context: Context): String =
        "implicit_${context.packageName}"

    private suspend fun isDndActive(context: Context, nm: NotificationManager): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            isDndRuleActive(context, nm)
        } else {
            getAutoDndActive()
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun isDndRuleActive(context: Context, nm: NotificationManager): Boolean {
        if (!nm.isNotificationPolicyAccessGranted) return false
        val implicitId = getImplicitZenRuleId(context)
        val conditionId = getZenConditionId(context)
        val ruleId = runCatching { nm.automaticZenRules }
            .getOrDefault(emptyMap())
            .entries
            .firstOrNull { (id, rule) -> id != implicitId && rule.conditionId == conditionId }
            ?.key ?: return false
        val conditionActive = runCatching {
            nm.getAutomaticZenRuleState(ruleId) == Condition.STATE_TRUE
        }.getOrDefault(false)
        return conditionActive
    }

    internal suspend fun getActiveMode(context: Context): String? {
        val nm = context.getSystemService<NotificationManager>()
        if (nm != null && isDndActive(context, nm)) return AutoControlMode.DND.value
        if (getSavedRingerMode() != null) return AutoControlMode.SILENT.value
        return null
    }

    private suspend fun getSavedRingerMode(): Int? =
        androidAppSettingsRepository.getSettings().first().autoModeState.ringerModeBeforeSilent

    private suspend fun saveRingerModeBeforeSilent(ringerMode: Int?) {
        androidAppSettingsRepository.updateSettings {
            it.copy(autoModeState = it.autoModeState.copy(ringerModeBeforeSilent = ringerMode))
        }
    }

    private suspend fun getAutoDndActive(): Boolean =
        androidAppSettingsRepository.getSettings().first().autoModeState.autoDndActive

    private suspend fun setAutoDndActive(active: Boolean) {
        androidAppSettingsRepository.updateSettings {
            it.copy(autoModeState = it.autoModeState.copy(autoDndActive = active))
        }
    }

    private suspend fun clearAutoDndActiveIfNeeded() {
        if (getAutoDndActive()) {
            setAutoDndActive(false)
        }
    }
}
