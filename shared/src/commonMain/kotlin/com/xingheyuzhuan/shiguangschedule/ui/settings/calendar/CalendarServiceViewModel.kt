package com.xingheyuzhuan.shiguangschedule.ui.settings.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CalDavConfig
import com.xingheyuzhuan.shiguangschedule.data.model.CalendarSyncTarget
import com.xingheyuzhuan.shiguangschedule.data.repository.ApiConfigRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.tool.calendar.CalendarExportFacade
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.KoinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.error_export_failed
import shiguangschedule.shared.generated.resources.error_ics_export_data_failed
import shiguangschedule.shared.generated.resources.error_sync_calendar_failed
import shiguangschedule.shared.generated.resources.toast_caldav_config_saved
import shiguangschedule.shared.generated.resources.toast_caldav_sync_failed
import shiguangschedule.shared.generated.resources.toast_caldav_sync_success
import shiguangschedule.shared.generated.resources.toast_caldav_test_failed
import shiguangschedule.shared.generated.resources.toast_caldav_test_success
import shiguangschedule.shared.generated.resources.toast_save_failed
import shiguangschedule.shared.generated.resources.toast_sync_calendar_success
import shiguangschedule.shared.generated.resources.toast_unknown_error

@KoinViewModel
class CalendarServiceViewModel(
    private val calendarExportFacade: CalendarExportFacade,
    private val apiConfigRepository: ApiConfigRepository,
    private val appSettingsRepository: AppSettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CalendarServiceUiState())
    val uiState = _uiState.asStateFlow()

    private val _events = Channel<CalendarServiceEvent>()
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            appSettingsRepository.getAppSettings().collect { settings ->
                _uiState.value = _uiState.value.copy(autoSyncTargets = settings.autoSyncCalendarTargets)
            }
        }
        viewModelScope.launch {
            apiConfigRepository.getCalDavConfig().collect { config ->
                _uiState.value = _uiState.value.copy(
                    calDavUrl = config?.url ?: "",
                    calDavUsername = config?.username ?: "",
                    calDavPassword = config?.password ?: ""
                )
            }
        }
    }

    fun onWriteToLocalCalendarClick() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                val success = calendarExportFacade.syncCurrentToSystemCalendar()
                val message = if (success) getString(Res.string.toast_sync_calendar_success)
                              else getString(Res.string.error_sync_calendar_failed)
                _events.send(CalendarServiceEvent.ShowMessage(message))
            } catch (_: Exception) {
                _events.send(CalendarServiceEvent.ShowMessage(getString(Res.string.error_sync_calendar_failed)))
            } finally {
                _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }

    fun onCalDavSyncClick() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                val result = calendarExportFacade.uploadCurrentToCalDav()
                val message = if (result.isSuccess) getString(Res.string.toast_caldav_sync_success)
                              else getString(Res.string.toast_caldav_sync_failed, result.exceptionOrNull()?.message ?: getString(Res.string.toast_unknown_error))
                _events.send(CalendarServiceEvent.ShowMessage(message))
            } catch (e: Exception) {
                _events.send(CalendarServiceEvent.ShowMessage(getString(Res.string.toast_caldav_sync_failed, e.message ?: getString(Res.string.toast_unknown_error))))
            } finally {
                _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }

    fun onCalDavConfigClick() {
        _uiState.value = _uiState.value.copy(showCalDavConfigDialog = true)
    }

    fun onSyncServiceSettingsClick() {
        _uiState.value = _uiState.value.copy(showSyncServiceDialog = true)
    }

    fun onAutoSyncTargetChanged(target: CalendarSyncTarget, enabled: Boolean) {
        viewModelScope.launch {
            val current = appSettingsRepository.getAppSettingsOnce()
            val updated = if (enabled) current.autoSyncCalendarTargets + target else current.autoSyncCalendarTargets - target
            appSettingsRepository.insertOrUpdateAppSettings(current.copy(autoSyncCalendarTargets = updated))
        }
    }

    /** 用输入框当前值测试 CalDAV 连接（创建并删除验证合集），不保存配置。 */
    fun onTestCalDavConfig(url: String, username: String, password: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isTestingCalDav = true)
            try {
                val config = CalDavConfig(url.trim(), username.trim(), password.trim())
                val result = calendarExportFacade.testCalDavConnection(config)
                val message = if (result.isSuccess) getString(Res.string.toast_caldav_test_success)
                              else getString(Res.string.toast_caldav_test_failed, result.exceptionOrNull()?.message ?: getString(Res.string.toast_unknown_error))
                _events.send(CalendarServiceEvent.ShowMessage(message))
            } catch (e: Exception) {
                _events.send(CalendarServiceEvent.ShowMessage(getString(Res.string.toast_caldav_test_failed, e.message ?: getString(Res.string.toast_unknown_error))))
            } finally {
                _uiState.value = _uiState.value.copy(isTestingCalDav = false)
            }
        }
    }

    /** 纯保存 CalDAV 配置，不触发任何服务调用。 */
    fun onSaveCalDavConfig(url: String, username: String, password: String) {
        viewModelScope.launch {
            try {
                apiConfigRepository.saveCalDavConfig(CalDavConfig(url.trim(), username.trim(), password.trim()))
                _events.send(CalendarServiceEvent.ShowMessage(getString(Res.string.toast_caldav_config_saved)))
            } catch (e: Exception) {
                _events.send(CalendarServiceEvent.ShowMessage(getString(Res.string.toast_save_failed, e.message ?: getString(Res.string.toast_unknown_error))))
            } finally {
                dismissDialog()
            }
        }
    }

    fun onExportIcsClick() {
        _uiState.value = _uiState.value.copy(showIcsExportDialog = true)
    }

    fun dismissDialog() {
        _uiState.value = _uiState.value.copy(showIcsExportDialog = false, showCalDavConfigDialog = false, showSyncServiceDialog = false)
    }

    fun onExportIcsTableSelected(tableId: String, alarmMinutes: Int?) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                val icsContent = calendarExportFacade.exportIcsString(tableId, alarmMinutes)
                if (icsContent != null) {
                    _events.send(CalendarServiceEvent.LaunchExportIcsFileCreator(icsContent))
                } else {
                    val message = getString(Res.string.error_ics_export_data_failed)
                    _events.send(CalendarServiceEvent.ShowMessage(message))
                }
            } catch (e: Exception) {
                val message = getString(Res.string.error_export_failed, e.message ?: "")
                _events.send(CalendarServiceEvent.ShowMessage(message))
            } finally {
                _uiState.value = _uiState.value.copy(isLoading = false)
                dismissDialog()
            }
        }
    }
}

data class CalendarServiceUiState(
    val isLoading: Boolean = false,
    val isTestingCalDav: Boolean = false,
    val showIcsExportDialog: Boolean = false,
    val showCalDavConfigDialog: Boolean = false,
    val showSyncServiceDialog: Boolean = false,
    val autoSyncTargets: Set<CalendarSyncTarget> = emptySet(),
    val calDavUrl: String = "",
    val calDavUsername: String = "",
    val calDavPassword: String = ""
)

sealed class CalendarServiceEvent {
    data class LaunchExportIcsFileCreator(val icsContent: String) : CalendarServiceEvent()
    data class ShowMessage(val message: String) : CalendarServiceEvent()
}
