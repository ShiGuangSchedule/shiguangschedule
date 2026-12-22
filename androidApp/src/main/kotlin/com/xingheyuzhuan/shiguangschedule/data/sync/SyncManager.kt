package com.xingheyuzhuan.shiguangschedule.data.sync

import android.content.Context
import android.util.Log
import com.xingheyuzhuan.shiguangschedule.data.repository.StyleSettingsRepository
import com.xingheyuzhuan.shiguangschedule.widget.updateAllWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.milliseconds

/**
 * 平台层同步管理器（Android 端）。
 * 仅负责响应共享层同步完成信号与 Android 本地样式更新，刷新系统 Widget。
 */
@OptIn(FlowPreview::class)
@Single(createdAtStart = true)
class SyncManager(
    private val appContext: Context,
    private val widgetDataSynchronizer: WidgetDataSynchronizer,
    private val styleSettingsRepository: StyleSettingsRepository
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        // 1. 监听 KMP 共享层的同步完成信号（课表变更与公共提醒设置变更）
        widgetDataSynchronizer.syncCompletedFlow
            .debounce(300L.milliseconds)
            .onEach {
                Log.d("SyncManager", "收到共享层同步完成通知，正在刷新小组件...")
                updateAllWidgets(appContext)
            }
            .launchIn(scope)

        // 2. 监听 Android 端专属的样式更新事件
        styleSettingsRepository.styleUpdatedFlow
            .debounce(300L.milliseconds)
            .onEach {
                Log.d("SyncManager", "收到样式更改通知，正在刷新小组件...")
                updateAllWidgets(appContext)
            }
            .launchIn(scope)

        Log.d("SyncManager", "Android 平台同步调度器初始化完毕。")
    }
}
