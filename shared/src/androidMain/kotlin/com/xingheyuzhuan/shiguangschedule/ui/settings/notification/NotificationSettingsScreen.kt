@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xingheyuzhuan.shiguangschedule.ui.settings.notification

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xingheyuzhuan.shiguangschedule.data.model.AutoControlMode
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.SettingsGroupCard
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsExpandableRow
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsIcon
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsRow
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsStepperRow
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsSwitchRow
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.action_go_to_settings
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.chevron_right_24px
import shiguangschedule.shared.generated.resources.desc_auto_mode_end_delay
import shiguangschedule.shared.generated.resources.desc_auto_mode_start_advance
import shiguangschedule.shared.generated.resources.desc_compat_wearable_sync
import shiguangschedule.shared.generated.resources.dialog_text_dnd_permission
import shiguangschedule.shared.generated.resources.dialog_text_exact_alarm_permission
import shiguangschedule.shared.generated.resources.dialog_text_notification_permission_denied
import shiguangschedule.shared.generated.resources.dialog_title_auto_mode_selection
import shiguangschedule.shared.generated.resources.dialog_title_dnd_permission
import shiguangschedule.shared.generated.resources.dialog_title_exact_alarm_permission
import shiguangschedule.shared.generated.resources.dialog_title_notification_permission_denied
import shiguangschedule.shared.generated.resources.item_auto_mode_end_delay
import shiguangschedule.shared.generated.resources.item_auto_mode_start_advance
import shiguangschedule.shared.generated.resources.item_auto_mode_time_offset
import shiguangschedule.shared.generated.resources.item_background_and_autostart
import shiguangschedule.shared.generated.resources.item_compat_wearable_sync
import shiguangschedule.shared.generated.resources.item_course_reminder
import shiguangschedule.shared.generated.resources.item_dnd_permission
import shiguangschedule.shared.generated.resources.item_exact_alarm_permission
import shiguangschedule.shared.generated.resources.item_ignore_battery_optimization
import shiguangschedule.shared.generated.resources.item_promoted_notifications
import shiguangschedule.shared.generated.resources.item_remind_time_before
import shiguangschedule.shared.generated.resources.section_title_general
import shiguangschedule.shared.generated.resources.section_title_permission
import shiguangschedule.shared.generated.resources.status_authorized
import shiguangschedule.shared.generated.resources.status_unauthorized
import shiguangschedule.shared.generated.resources.title_course_notification_settings
import shiguangschedule.shared.generated.resources.unit_minute

@Composable
fun NotificationSettingsScreen(
    onBack: () -> Unit,
    viewModel: NotificationSettingsViewModel = koinViewModel()
) {
    val settingPadding = 16.dp
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsState()
    val permissions by viewModel.permissionsState.collectAsState()

    var showAutoModeDialog by remember { mutableStateOf(false) }
    var showNotificationPermissionDialog by remember { mutableStateOf(false) }
    var showExactAlarmDialog by remember { mutableStateOf(false) }
    var showDndPermissionDialog by remember { mutableStateOf(false) }

    val isAndroid16Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
    val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** 同步查询精确闹钟权限 */
    fun isExactAlarmGranted(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }

    /** 同步查询勿扰权限 */
    fun isDndGranted(): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            if (!isExactAlarmGranted()) {
                showExactAlarmDialog = true
            } else {
                viewModel.onReminderEnabledChanged(true)
            }
        } else {
            showNotificationPermissionDialog = true
        }
    }

    /** 开启课程提醒前的统一检查入口 */
    fun attemptToEnableReminder() {
        val notificationEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!notificationEnabled) {
            if (isAndroid13Plus) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                showNotificationPermissionDialog = true
            }
        } else if (!isExactAlarmGranted()) {
            showExactAlarmDialog = true
        } else {
            viewModel.onReminderEnabledChanged(true)
        }
    }

    /** 保存上课自动模式前的统一检查入口 */
    fun handleAutoModeSelected(mode: AutoControlMode) {
        if (mode == AutoControlMode.OFF) {
            viewModel.onAutoControlModeChanged(mode)
            return
        }
        if (!isExactAlarmGranted()) {
            showExactAlarmDialog = true
            return
        }
        if (!isDndGranted()) {
            showDndPermissionDialog = true
            return
        }
        viewModel.onAutoControlModeChanged(mode)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.title_course_notification_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.arrow_back_24px),
                            contentDescription = null
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        if (!uiState.isReady) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding))
        } else {
            val appSettings = uiState.appSettings
            val androidSettings = uiState.androidSettings

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = settingPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 常规分组
                SettingsGroupCard(
                    modifier = Modifier.padding(top = 8.dp),
                    title = stringResource(Res.string.section_title_general)
                ) {
                    item {
                        SettingsSwitchRow(
                            title = stringResource(Res.string.item_course_reminder),
                            checked = appSettings.reminderEnabled,
                            onCheckedChange = { targetEnabled ->
                                if (targetEnabled) {
                                    attemptToEnableReminder()
                                } else {
                                    viewModel.onReminderEnabledChanged(false)
                                }
                            }
                        )
                    }

                    item {
                        SettingsStepperRow(
                            title = stringResource(Res.string.item_remind_time_before),
                            value = appSettings.remindBeforeMinutes,
                            onValueChange = viewModel::onRemindBeforeMinutesChanged,
                            minValue = 0,
                            maxValue = 60,
                            step = 1,
                            unit = stringResource(Res.string.unit_minute)
                        )
                    }

                    item {
                        SettingsRow(
                            title = stringResource(Res.string.dialog_title_auto_mode_selection),
                            onClick = { showAutoModeDialog = true },
                            trailing = {
                                Text(
                                    text = stringResource(androidSettings.autoControlMode.labelRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                    }

                    item {
                        SettingsExpandableRow(
                            title = stringResource(Res.string.item_auto_mode_time_offset)
                        ) {
                            item {
                                SettingsStepperRow(
                                    title = stringResource(Res.string.item_auto_mode_start_advance),
                                    subtitle = stringResource(Res.string.desc_auto_mode_start_advance),
                                    value = androidSettings.autoModeOffset.start,
                                    onValueChange = viewModel::onAutoModeStartOffsetChanged,
                                    minValue = 0,
                                    maxValue = 60,
                                    step = 1,
                                    unit = stringResource(Res.string.unit_minute)
                                )
                            }
                            item {
                                SettingsStepperRow(
                                    title = stringResource(Res.string.item_auto_mode_end_delay),
                                    subtitle = stringResource(Res.string.desc_auto_mode_end_delay),
                                    value = androidSettings.autoModeOffset.end,
                                    onValueChange = viewModel::onAutoModeEndOffsetChanged,
                                    minValue = 0,
                                    maxValue = 60,
                                    step = 1,
                                    unit = stringResource(Res.string.unit_minute)
                                )
                            }
                        }
                    }

                    if (isAndroid16Plus) {
                        item {
                            SettingsSwitchRow(
                                title = stringResource(Res.string.item_compat_wearable_sync),
                                subtitle = stringResource(Res.string.desc_compat_wearable_sync),
                                checked = androidSettings.compatWearableSync,
                                onCheckedChange = viewModel::onCompatWearableSyncChanged
                            )
                        }
                    }
                }

                // 权限分组
                SettingsGroupCard(
                    title = stringResource(Res.string.section_title_permission)
                ) {
                    item {
                        PermissionItem(
                            title = stringResource(Res.string.item_exact_alarm_permission),
                            isGranted = permissions.hasExactAlarmPermission,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = "package:${context.packageName}".toUri()
                                    }
                                    context.startActivity(intent)
                                }
                            }
                        )
                    }

                    item {
                        PermissionItem(
                            title = stringResource(Res.string.item_dnd_permission),
                            isGranted = permissions.hasDndPermission,
                            onClick = {
                                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                                context.startActivity(intent)
                            }
                        )
                    }

                    item {
                        PermissionItem(
                            title = stringResource(Res.string.item_ignore_battery_optimization),
                            isGranted = permissions.isIgnoringBatteryOptimizations,
                            onClick = {
                                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                context.startActivity(intent)
                            }
                        )
                    }

                    if (isAndroid16Plus) {
                        item {
                            PermissionItem(
                                title = stringResource(Res.string.item_promoted_notifications),
                                isGranted = permissions.canPostPromotedNotifications,
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    context.startActivity(intent)
                                }
                            )
                        }
                    }

                    item {
                        SettingsRow(
                            title = stringResource(Res.string.item_background_and_autostart),
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = "package:${context.packageName}".toUri()
                                }
                                context.startActivity(intent)
                            },
                            trailing = {
                                SettingsIcon(
                                    imageVector = vectorResource(Res.drawable.chevron_right_24px)
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }

            if (showAutoModeDialog) {
                AutoModeSelectionDialog(
                    currentMode = androidSettings.autoControlMode,
                    onDismiss = { showAutoModeDialog = false },
                    onConfirm = { mode ->
                        showAutoModeDialog = false
                        handleAutoModeSelected(mode)
                    }
                )
            }

            if (showNotificationPermissionDialog) {
                AlertDialog(
                    onDismissRequest = { showNotificationPermissionDialog = false },
                    title = { Text(stringResource(Res.string.dialog_title_notification_permission_denied)) },
                    text = { Text(stringResource(Res.string.dialog_text_notification_permission_denied)) },
                    confirmButton = {
                        Button(onClick = {
                            showNotificationPermissionDialog = false
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            context.startActivity(intent)
                        }) {
                            Text(stringResource(Res.string.action_go_to_settings))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNotificationPermissionDialog = false }) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                    }
                )
            }

            if (showExactAlarmDialog) {
                AlertDialog(
                    onDismissRequest = { showExactAlarmDialog = false },
                    title = { Text(stringResource(Res.string.dialog_title_exact_alarm_permission)) },
                    text = { Text(stringResource(Res.string.dialog_text_exact_alarm_permission)) },
                    confirmButton = {
                        Button(onClick = {
                            showExactAlarmDialog = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = "package:${context.packageName}".toUri()
                                }
                                context.startActivity(intent)
                            }
                        }) {
                            Text(stringResource(Res.string.action_go_to_settings))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExactAlarmDialog = false }) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                    }
                )
            }

            if (showDndPermissionDialog) {
                AlertDialog(
                    onDismissRequest = { showDndPermissionDialog = false },
                    title = { Text(stringResource(Res.string.dialog_title_dnd_permission)) },
                    text = { Text(stringResource(Res.string.dialog_text_dnd_permission)) },
                    confirmButton = {
                        Button(onClick = {
                            showDndPermissionDialog = false
                            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                            context.startActivity(intent)
                        }) {
                            Text(stringResource(Res.string.action_go_to_settings))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDndPermissionDialog = false }) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                    }
                )
            }
        }
    }
}

/** 权限项：右侧展示“已授权/未授权”状态 */
@Composable
private fun PermissionItem(
    title: String,
    isGranted: Boolean,
    onClick: () -> Unit
) {
    SettingsRow(
        title = title,
        onClick = onClick,
        trailing = {
            Text(
                text = stringResource(if (isGranted) Res.string.status_authorized else Res.string.status_unauthorized),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold
            )
        }
    )
}

/** 上课自动模式选择弹窗 */
@Composable
private fun AutoModeSelectionDialog(
    currentMode: AutoControlMode,
    onDismiss: () -> Unit,
    onConfirm: (AutoControlMode) -> Unit
) {
    var selectedMode by remember { mutableStateOf(currentMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.dialog_title_auto_mode_selection)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                AutoControlMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedMode == mode, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(mode.labelRes),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedMode) }) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        }
    )
}