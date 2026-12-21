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
import com.xingheyuzhuan.shiguangschedule.MainActivity
import com.xingheyuzhuan.shiguangschedule.R
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode

/**
 * 上课自动模式（勿扰 / 静音）的统一控制器。
 *
 * 解决两个核心平台问题：
 * 1. Android 15+ 使用显式 [AutomaticZenRule] 管理勿扰状态，
 *    并在退出、关闭或状态校准时将规则置为 [Condition.STATE_FALSE]（以及清理旧版遗留的
 *    `implicit_<packageName>` 规则），彻底杜绝重启后系统 `readXml` 重新拉起勿扰模式。
 * 2. Android 17+ 后台音频加固拦截后台 BroadcastReceiver 直接调用
 *    [AudioManager.setRingerMode]，通过瞬时 `specialUse` 前台服务 [AutoModeControlService]
 *    完成静音与恢复，并记录/还原上课前的原始铃声模式（如正常或振动）。
 */
object AutoModeController {

    private const val TAG = "AutoModeController"
    private const val PREFS_NAME = "auto_mode_runtime_state"
    private const val KEY_ACTIVE_MODE = "active_mode"
    private const val KEY_SAVED_RINGER_MODE = "saved_ringer_mode"
    private const val KEY_ZEN_RULE_ID = "zen_rule_id"
    private const val UNSET_RINGER_MODE = -1
    private const val ZEN_CONDITION_PATH = "class_auto_dnd"

    private val lock = Any()

    private val VALID_RINGER_MODES = setOf(
        AudioManager.RINGER_MODE_SILENT,
        AudioManager.RINGER_MODE_VIBRATE,
        AudioManager.RINGER_MODE_NORMAL
    )

    /**
     * 闹钟触发：进入上课自动模式。
     */
    fun enterMode(
        context: Context,
        modeType: AutoControlMode,
        preferForegroundService: Boolean = false
    ) = synchronized(lock) {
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
     * 无论用户上课期间是否切换了配置模式，都会清理当前激活的自动模式并保证勿扰规则置为非激活态。
     */
    fun exitOnClassEnd(
        context: Context,
        configuredMode: AutoControlMode,
        preferForegroundService: Boolean = false
    ) = synchronized(lock) {
        val activeMode = getActiveMode(context)
        val shouldRemoveDndRule = configuredMode != AutoControlMode.DND

        // 无论配置是否已切换，先确保本应用勿扰规则已退出，避免遗留 STATE_TRUE
        val dndOnlyIfOwned = Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                configuredMode != AutoControlMode.DND
        disableDndLocked(
            context = context,
            removeRule = shouldRemoveDndRule,
            onlyIfOwned = dndOnlyIfOwned
        )

        // 如果当前激活过静音，或当前配置仍为静音模式（兼容旧版本升级后首次下课），则恢复铃声模式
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
     * 用户关闭自动模式时调用：彻底退出并移除规则、恢复静音前状态。
     */
    fun cleanupOnDisable(
        context: Context,
        preferForegroundService: Boolean = false
    ) = synchronized(lock) {
        cleanupOnDisableLocked(context, preferForegroundService)
    }

    /**
     * 调度器 / 开机 / 课表变更时的状态校准。
     *
     * 特别处理：
     * - 当 `shouldBeModeOn == false` 时，强制确保本应用的勿扰规则为 `STATE_FALSE` 并清理旧版 `implicit_` 规则；
     *   若本应用之前切换过静音，则恢复原铃声模式。
     * - 当 `shouldBeModeOn == true` 且本应用尚未处于目标激活态时，进入对应模式；
     *   若已处于该激活态则不重复触发，避免覆盖用户在课中手动关闭的操作。
     */
    fun reconcileState(
        context: Context,
        configuredMode: AutoControlMode,
        shouldBeModeOn: Boolean
    ) = synchronized(lock) {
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
                // 切换到静音模式时，彻底清理并移除不再使用的勿扰规则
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

    private fun cleanupOnDisableLocked(context: Context, preferForegroundService: Boolean) {
        disableDndLocked(context, removeRule = true, onlyIfOwned = true)
        exitSilentLocked(context, onlyIfOwned = true, preferForegroundService = preferForegroundService)
    }

    private fun enableDndLocked(context: Context) {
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
            setActiveMode(context, AutoControlMode.DND.value)
            Log.i(TAG, "已开启上课勿扰模式")
        } catch (e: Exception) {
            Log.e(TAG, "开启上课勿扰模式失败", e)
        }
    }

    private fun disableDndLocked(
        context: Context,
        removeRule: Boolean,
        onlyIfOwned: Boolean
    ) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            if (getActiveMode(context) == AutoControlMode.DND.value) {
                setActiveMode(context, null)
            }
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                disableDndViaAutomaticRule(context, nm, removeRule)
                cleanupLegacyImplicitRuleLocked(context)
            } else {
                if (!onlyIfOwned || getActiveMode(context) == AutoControlMode.DND.value) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
            }
            if (getActiveMode(context) == AutoControlMode.DND.value) {
                setActiveMode(context, null)
            }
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

        val savedId = getSavedZenRuleId(context)
        if (!savedId.isNullOrEmpty() && savedId != implicitId && rules.containsKey(savedId)) {
            matchingIds.add(savedId)
        }

        val inactiveSummary = context.getString(R.string.auto_mode_zen_rule_inactive_summary)
        for (ruleId in matchingIds) {
            val ruleCondId = rules[ruleId]?.conditionId ?: conditionId
            // 先显式置为 STATE_FALSE，确保清除系统内的 conditionOverride 并把 XML 写回 state="0"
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

        if (removeRule) {
            setSavedZenRuleId(context, null)
        }
    }

    /**
     * 清理旧版通过 `setInterruptionFilter` 留下的 `implicit_<packageName>` 规则。
     * 该规则在 Android 15+ 上被用户手动关闭勿扰时仅记录内存态 `OVERRIDE_DEACTIVATE`，
     * XML 中仍残留 `state="1"`，导致每次重启都会自动拉起勿扰。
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

        val savedId = getSavedZenRuleId(context)
        if (!savedId.isNullOrEmpty() && savedId != implicitId && rules.containsKey(savedId)) {
            return savedId
        }

        val existingEntry = rules.entries.firstOrNull { (id, rule) ->
            id != implicitId && rule.conditionId == conditionId
        }
        if (existingEntry != null) {
            setSavedZenRuleId(context, existingEntry.key)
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
            setSavedZenRuleId(context, newId)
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

    private fun enableSilentLocked(context: Context, preferForegroundService: Boolean) {
        val audioManager = context.getSystemService<AudioManager>() ?: return
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "未授予勿扰模式权限，跳过开启静音")
            return
        }

        val currentRinger = audioManager.ringerMode
        val wasAlreadySilentOwned = getActiveMode(context) == AutoControlMode.SILENT.value

        if (currentRinger == AudioManager.RINGER_MODE_SILENT) {
            if (!wasAlreadySilentOwned) {
                saveRingerModeBeforeSilent(context, currentRinger)
            }
            setActiveMode(context, AutoControlMode.SILENT.value)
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
                saveRingerModeBeforeSilent(context, currentRinger)
            }
            setActiveMode(context, AutoControlMode.SILENT.value)
        } else {
            Log.w(TAG, "未能将设备切换至静音模式（可能受后台音频策略限制）")
        }
    }

    private fun exitSilentLocked(
        context: Context,
        onlyIfOwned: Boolean,
        preferForegroundService: Boolean
    ) {
        val wasOwned = getActiveMode(context) == AutoControlMode.SILENT.value
        if (onlyIfOwned && !wasOwned) return

        val savedRinger = getSavedRingerMode(context)
        val restoreMode = if (wasOwned && savedRinger in VALID_RINGER_MODES) {
            savedRinger
        } else {
            AudioManager.RINGER_MODE_NORMAL
        }

        val audioManager = context.getSystemService<AudioManager>()
        val nm = context.getSystemService<NotificationManager>()
        if (audioManager == null || nm == null || !nm.isNotificationPolicyAccessGranted) {
            if (wasOwned) {
                setActiveMode(context, null)
                saveRingerModeBeforeSilent(context, UNSET_RINGER_MODE)
            }
            return
        }

        val currentRinger = audioManager.ringerMode
        // 仅在设备当前仍为静音且上课前非静音时还原，尊重用户课中手动切换，也不强行取消原本的静音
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
            setActiveMode(context, null)
            saveRingerModeBeforeSilent(context, UNSET_RINGER_MODE)
        }
    }

    /**
     * 执行铃声模式切换：
     * - Android 17+（API 37）在后台闹钟场景优先通过瞬时前台服务 [AutoModeControlService] 切换；
     * - 非闹钟场景（如前台设置页）先尝试直接切换，若被系统静默忽略则再尝试前台服务兜底。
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

        // 若直接调用被系统静默拦截（例如 Android 17 后台音频加固），尝试通过瞬时前台服务兜底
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
        Uri.parse("condition://${context.packageName}/$ZEN_CONDITION_PATH")

    private fun getImplicitZenRuleId(context: Context): String =
        "implicit_${context.packageName}"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal fun getActiveMode(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_MODE, null)

    private fun setActiveMode(context: Context, mode: String?) {
        prefs(context).edit().apply {
            if (mode == null) remove(KEY_ACTIVE_MODE) else putString(KEY_ACTIVE_MODE, mode)
        }.commit()
    }

    private fun getSavedRingerMode(context: Context): Int =
        prefs(context).getInt(KEY_SAVED_RINGER_MODE, UNSET_RINGER_MODE)

    private fun saveRingerModeBeforeSilent(context: Context, ringerMode: Int) {
        prefs(context).edit().apply {
            if (ringerMode == UNSET_RINGER_MODE) {
                remove(KEY_SAVED_RINGER_MODE)
            } else {
                putInt(KEY_SAVED_RINGER_MODE, ringerMode)
            }
        }.commit()
    }

    private fun getSavedZenRuleId(context: Context): String? =
        prefs(context).getString(KEY_ZEN_RULE_ID, null)

    private fun setSavedZenRuleId(context: Context, ruleId: String?) {
        prefs(context).edit().apply {
            if (ruleId == null) remove(KEY_ZEN_RULE_ID) else putString(KEY_ZEN_RULE_ID, ruleId)
        }.commit()
    }
}
