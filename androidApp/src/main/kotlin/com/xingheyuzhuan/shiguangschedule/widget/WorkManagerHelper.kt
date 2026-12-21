package com.xingheyuzhuan.shiguangschedule.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.xingheyuzhuan.shiguangschedule.widget.compact.CompactNativeProvider
import com.xingheyuzhuan.shiguangschedule.widget.double_days.DoubleDaysNativeProvider
import com.xingheyuzhuan.shiguangschedule.widget.list_vertical.ListVerticalNativeProvider
import com.xingheyuzhuan.shiguangschedule.widget.tiny.TinyNativeProvider
import java.util.concurrent.TimeUnit

/**
 * 负责调度和取消小组件与课程后台同步相关定期任务的通用帮助类。
 */
object WorkManagerHelper {

    private const val UI_UPDATE_WORK_NAME = "WidgetUiUpdateWorker_Periodic"
    private const val FULL_DATA_SYNC_WORK_NAME = "FullDataSyncWorker_Periodic"

    fun schedulePeriodicWork(context: Context) {
        Log.d("WidgetWorkManager", "正在调度小组件定期任务...")

        // 调度小组件UI更新任务 (每15分钟)
        val uiUpdateWorkRequest = PeriodicWorkRequestBuilder<WidgetUiUpdateWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UI_UPDATE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            uiUpdateWorkRequest
        )

        scheduleFullDataSync(context)
    }

    /**
     * 调度每日全量课表同步任务，确保未添加桌面小组件的用户也能持续更新未来 7 天的提醒与自动模式调度数据。
     */
    fun scheduleFullDataSync(context: Context) {
        val fullDataSyncWorkRequest = PeriodicWorkRequestBuilder<FullDataSyncWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            FULL_DATA_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            fullDataSyncWorkRequest
        )
    }

    fun cancelAllWork(context: Context) {
        if (hasAnyActiveWidgets(context)) {
            Log.d("WidgetWorkManager", "仍有其他规格的小组件处于启用状态，保留小组件 UI 定期刷新任务。")
            return
        }
        Log.d("WidgetWorkManager", "所有小组件已移除，取消小组件 UI 定期刷新任务（保留每日课表数据同步任务）。")
        WorkManager.getInstance(context).cancelUniqueWork(UI_UPDATE_WORK_NAME)
    }

    private fun hasAnyActiveWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val providers = listOf(
            TinyNativeProvider::class.java,
            CompactNativeProvider::class.java,
            DoubleDaysNativeProvider::class.java,
            ListVerticalNativeProvider::class.java
        )
        return providers.any { provider ->
            manager.getAppWidgetIds(ComponentName(context, provider)).isNotEmpty()
        }
    }
}