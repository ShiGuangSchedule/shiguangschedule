@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xingheyuzhuan.shiguangschedule.ui.settings.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.di.AppStorage
import com.xingheyuzhuan.shiguangschedule.data.model.CalendarSyncTarget
import com.xingheyuzhuan.shiguangschedule.tool.FileManagerCallbacks
import com.xingheyuzhuan.shiguangschedule.tool.calendar.CalendarExportFacade
import com.xingheyuzhuan.shiguangschedule.tool.rememberFileManager
import com.xingheyuzhuan.shiguangschedule.ui.components.CourseTablePickerDialog
import com.xingheyuzhuan.shiguangschedule.ui.components.NativeNumberPicker
import com.xingheyuzhuan.shiguangschedule.ui.components.ShareDialog
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.SettingsGroupCard
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsIcon
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items.SettingsRow
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.SYSTEM
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.account_circle_24px
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.action_next_step
import shiguangschedule.shared.generated.resources.action_test_connection
import shiguangschedule.shared.generated.resources.action_testing
import shiguangschedule.shared.generated.resources.alarm_option_none
import shiguangschedule.shared.generated.resources.alarm_option_on_time
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.chevron_right_24px
import shiguangschedule.shared.generated.resources.desc_caldav_sync
import shiguangschedule.shared.generated.resources.desc_caldav_unconfigured
import shiguangschedule.shared.generated.resources.desc_export_ics
import shiguangschedule.shared.generated.resources.desc_sync_service_settings
import shiguangschedule.shared.generated.resources.desc_write_local_calendar
import shiguangschedule.shared.generated.resources.dialog_title_ics_export_settings
import shiguangschedule.shared.generated.resources.dialog_title_select_export_table
import shiguangschedule.shared.generated.resources.item_caldav_config
import shiguangschedule.shared.generated.resources.item_caldav_sync
import shiguangschedule.shared.generated.resources.item_export_ics
import shiguangschedule.shared.generated.resources.item_write_local_calendar
import shiguangschedule.shared.generated.resources.label_caldav_password
import shiguangschedule.shared.generated.resources.label_select_alarm_time
import shiguangschedule.shared.generated.resources.label_webdav_account
import shiguangschedule.shared.generated.resources.label_webdav_url
import shiguangschedule.shared.generated.resources.link_24px
import shiguangschedule.shared.generated.resources.lock_24px
import shiguangschedule.shared.generated.resources.section_calendar_tools
import shiguangschedule.shared.generated.resources.section_sync
import shiguangschedule.shared.generated.resources.snackbar_file_save_canceled
import shiguangschedule.shared.generated.resources.title_calendar_service
import shiguangschedule.shared.generated.resources.title_sync_service_settings
import shiguangschedule.shared.generated.resources.visibility_24px
import shiguangschedule.shared.generated.resources.visibility_off_24px
import kotlin.time.Clock

/**
 * 日历服务主界面。
 * 承载本地日历账号写入与 ICS 日历文件导出等日历相关服务入口。
 */
@Composable
fun CalendarServiceScreen(
    onBack: () -> Unit,
    viewModel: CalendarServiceViewModel = koinViewModel(),
    appStorage: AppStorage = koinInject()
) {
    val settingPadding = 16.dp

    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val snackbarFileSaveCanceled = stringResource(Res.string.snackbar_file_save_canceled)

    // 用于暂存导出的缓存路径和触发 ShareDialog 的路径状态
    var pendingShareFilePath by remember { mutableStateOf<String?>(null) }
    var shareFilePath by remember { mutableStateOf<String?>(null) }

    val fileManager = rememberFileManager(
        callbacks = FileManagerCallbacks(
            onFileExported = { success ->
                if (success) {
                    shareFilePath = pendingShareFilePath
                } else {
                    pendingShareFilePath = null
                    coroutineScope.launch { snackbarHostState.showSnackbar(snackbarFileSaveCanceled) }
                }
            }
        )
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is CalendarServiceEvent.LaunchExportIcsFileCreator -> {
                    val timestamp = Clock.System.now().toEpochMilliseconds()
                    val fileName = "shiguangschedule_$timestamp.ics"
                    val bytes = event.icsContent.encodeToByteArray()

                    val shareTempDir = appStorage.cacheDir / "share_temp"
                    val tempFilePath = shareTempDir / fileName
                    FileSystem.SYSTEM.createDirectories(shareTempDir)
                    FileSystem.SYSTEM.write(tempFilePath) {
                        write(bytes)
                    }
                    pendingShareFilePath = tempFilePath.toString()
                    fileManager.exportFile(fileName, bytes)
                }
                is CalendarServiceEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(Res.string.title_calendar_service)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.arrow_back_24px),
                                contentDescription = stringResource(Res.string.a11y_back)
                            )
                        }
                    }
                )
                if (uiState.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = settingPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsGroupCard(
                modifier = Modifier.padding(top = 8.dp),
                title = stringResource(Res.string.section_calendar_tools)
            ) {
                item {
                    SettingsRow(
                        title = stringResource(Res.string.item_export_ics),
                        subtitle = stringResource(Res.string.desc_export_ics),
                        onClick = { viewModel.onExportIcsClick() },
                        trailing = { SettingsIcon(imageVector = vectorResource(Res.drawable.chevron_right_24px)) }
                    )
                }
            }

            SettingsGroupCard(title = stringResource(Res.string.section_sync)) {
                item {
                    SettingsRow(
                        title = stringResource(Res.string.title_sync_service_settings),
                        subtitle = stringResource(Res.string.desc_sync_service_settings),
                        onClick = { viewModel.onSyncServiceSettingsClick() },
                        trailing = { SettingsIcon(imageVector = vectorResource(Res.drawable.chevron_right_24px)) }
                    )
                }
                if (CalendarExportFacade.isCalendarWriteSupported) {
                    item {
                        SettingsRow(
                            title = stringResource(Res.string.item_write_local_calendar),
                            subtitle = stringResource(Res.string.desc_write_local_calendar),
                            onClick = { viewModel.onWriteToLocalCalendarClick() },
                            trailing = { SettingsIcon(imageVector = vectorResource(Res.drawable.chevron_right_24px)) }
                        )
                    }
                }
                item {
                    SettingsRow(
                        title = stringResource(Res.string.item_caldav_sync),
                        subtitle = stringResource(Res.string.desc_caldav_sync),
                        onClick = { viewModel.onCalDavSyncClick() },
                        trailing = { SettingsIcon(imageVector = vectorResource(Res.drawable.chevron_right_24px)) }
                    )
                }
                item {
                    SettingsRow(
                        title = stringResource(Res.string.item_caldav_config),
                        subtitle = uiState.calDavUrl.ifBlank { stringResource(Res.string.desc_caldav_unconfigured) },
                        onClick = { viewModel.onCalDavConfigClick() },
                        trailing = { SettingsIcon(imageVector = vectorResource(Res.drawable.chevron_right_24px)) }
                    )
                }
            }

            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (uiState.showIcsExportDialog) {
        IcsExportDialog(
            onDismissRequest = viewModel::dismissDialog,
            onConfirm = { tableId, alarmMinutes ->
                viewModel.onExportIcsTableSelected(tableId, alarmMinutes)
            }
        )
    }

    if (uiState.showCalDavConfigDialog) {
        CalDavConfigDialog(
            url = uiState.calDavUrl,
            username = uiState.calDavUsername,
            password = uiState.calDavPassword,
            isTesting = uiState.isTestingCalDav,
            onDismissRequest = viewModel::dismissDialog,
            onSave = { url, username, password ->
                viewModel.onSaveCalDavConfig(url, username, password)
            },
            onTest = { url, username, password ->
                viewModel.onTestCalDavConfig(url, username, password)
            }
        )
    }

    if (uiState.showSyncServiceDialog) {
        SyncServiceSettingsDialog(
            selected = uiState.autoSyncTargets,
            onDismissRequest = viewModel::dismissDialog,
            onTargetChanged = { target, enabled -> viewModel.onAutoSyncTargetChanged(target, enabled) }
        )
    }

    shareFilePath?.let { path ->
        ShareDialog(
            filePath = path,
            onDismiss = {
                shareFilePath = null
                pendingShareFilePath = null
            }
        )
    }
}

/**
 * ICS 日历导出配置弹窗。
 * 包含闹铃提前时间配置步骤，确认后引导用户选择具体要导出的课表。
 */
@Composable
private fun IcsExportDialog(
    onDismissRequest: () -> Unit,
    onConfirm: (String, Int?) -> Unit
) {
    var alarmMinutes by remember { mutableStateOf<Int?>(15) }
    var showTablePicker by remember { mutableStateOf(false) }

    if (!showTablePicker) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = { Text(stringResource(Res.string.dialog_title_ics_export_settings)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(Res.string.label_select_alarm_time))
                    Spacer(modifier = Modifier.height(16.dp))
                    AlarmMinutesPicker(
                        modifier = Modifier.width(150.dp),
                        onValueSelected = { alarmMinutes = it },
                        itemHeight = 48.dp
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showTablePicker = true }) {
                    Text(stringResource(Res.string.action_next_step))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
        )
    } else {
        CourseTablePickerDialog(
            title = stringResource(Res.string.dialog_title_select_export_table),
            onDismissRequest = onDismissRequest,
            onTableSelected = { selectedTable ->
                onConfirm(selectedTable.id, alarmMinutes)
            }
        )
    }
}

/**
 * 闹铃提醒时间选项的本地化内部封装模型。
 */
private data class LocalizedAlarmOption(
    val value: Int?,
    private val displayString: String
) {
    override fun toString(): String = displayString
}

/**
 * 闹铃提前分钟数选择器组件。
 * 支持“无”、“准时”以及 1 到 60 分钟的选择。
 */
@Composable
private fun AlarmMinutesPicker(
    modifier: Modifier = Modifier,
    initialValue: Int? = 15,
    onValueSelected: (Int?) -> Unit,
    itemHeight: Dp
) {
    val alarmOptionNone = stringResource(Res.string.alarm_option_none)
    val alarmOptionOnTime = stringResource(Res.string.alarm_option_on_time)

    val localizedOptions = remember(alarmOptionNone, alarmOptionOnTime) {
        buildList {
            add(LocalizedAlarmOption(null, alarmOptionNone))
            add(LocalizedAlarmOption(0, alarmOptionOnTime))
            for (i in 1..60) {
                add(LocalizedAlarmOption(i, i.toString()))
            }
        }
    }

    val initialOption = remember(initialValue, localizedOptions) {
        localizedOptions.find { it.value == initialValue } ?: localizedOptions.find { it.value == 15 }!!
    }

    NativeNumberPicker(
        values = localizedOptions,
        selectedValue = initialOption,
        onValueChange = { onValueSelected(it.value) },
        modifier = modifier,
        itemHeight = itemHeight
    )
}

@Composable
private fun CalDavConfigDialog(
    url: String,
    username: String,
    password: String,
    isTesting: Boolean,
    onDismissRequest: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onTest: (String, String, String) -> Unit
) {
    var inputUrl by remember { mutableStateOf(url) }
    var inputUsername by remember { mutableStateOf(username) }
    var inputPassword by remember { mutableStateOf(password) }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.item_caldav_config)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    leadingIcon = {
                        Icon(imageVector = vectorResource(Res.drawable.account_circle_24px), contentDescription = null)
                    },
                    value = inputUsername,
                    onValueChange = { inputUsername = it },
                    label = { Text(stringResource(Res.string.label_webdav_account) + " *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    leadingIcon = {
                        Icon(imageVector = vectorResource(Res.drawable.lock_24px), contentDescription = null)
                    },
                    value = inputPassword,
                    onValueChange = { inputPassword = it },
                    label = { Text(stringResource(Res.string.label_caldav_password)) },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = vectorResource(
                                    if (passwordVisible) Res.drawable.visibility_off_24px
                                    else Res.drawable.visibility_24px
                                ),
                                contentDescription = null
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    leadingIcon = {
                        Icon(imageVector = vectorResource(Res.drawable.link_24px), contentDescription = null)
                    },
                    value = inputUrl,
                    onValueChange = { inputUrl = it },
                    label = { Text(stringResource(Res.string.label_webdav_url) + " *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(inputUrl, inputUsername, inputPassword) },
                enabled = !isTesting && inputUrl.isNotBlank() && inputUsername.isNotBlank()
            ) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onTest(inputUrl, inputUsername, inputPassword) },
                enabled = !isTesting && inputUrl.isNotBlank() && inputUsername.isNotBlank()
            ) {
                Text(stringResource(if (isTesting) Res.string.action_testing else Res.string.action_test_connection))
            }
        }
    )
}
@Composable
private fun SyncServiceSettingsDialog(
    selected: Set<CalendarSyncTarget>,
    onDismissRequest: () -> Unit,
    onTargetChanged: (CalendarSyncTarget, Boolean) -> Unit
) {
    val targets = remember {
        CalendarSyncTarget.entries.filter {
            it != CalendarSyncTarget.LOCAL_CALENDAR || CalendarExportFacade.isCalendarWriteSupported
        }
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.title_sync_service_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                targets.forEach { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTargetChanged(target, target !in selected) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = target in selected,
                            onCheckedChange = { checked -> onTargetChanged(target, checked) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(target.labelRes))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismissRequest) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
    )
}

