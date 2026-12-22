package com.xingheyuzhuan.shiguangschedule.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import com.xingheyuzhuan.shiguangschedule.R

/**
 * 瞬时前台服务，用于执行 [AudioManager.setRingerMode] 切换。
 */
class AutoModeControlService : Service() {

    companion object {
        private const val TAG = "AutoModeControlService"
        private const val CHANNEL_ID = "auto_mode_service_channel"
        private const val NOTIFICATION_ID = 50009
        private const val EXTRA_TARGET_RINGER_MODE = "extra_target_ringer_mode"
        private const val INVALID_RINGER_MODE = -1

        fun createRingerModeIntent(context: Context, targetRingerMode: Int): Intent {
            return Intent(context, AutoModeControlService::class.java).apply {
                putExtra(EXTRA_TARGET_RINGER_MODE, targetRingerMode)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须无条件先进入前台再停止，避免 startForegroundService 超时抛出异常
        startTransientForeground()
        try {
            val targetRingerMode = intent?.getIntExtra(EXTRA_TARGET_RINGER_MODE, INVALID_RINGER_MODE)
                ?: INVALID_RINGER_MODE
            if (targetRingerMode != INVALID_RINGER_MODE) {
                applyRingerMode(targetRingerMode)
            }
        } catch (e: Exception) {
            Log.e(TAG, "前台服务执行铃声模式切换失败", e)
        } finally {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startTransientForeground() {
        val nm = getSystemService<NotificationManager>()
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.auto_mode_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
            }
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.shiguang_logo_24px)
            .setContentTitle(getString(R.string.auto_mode_service_notification_title))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setSilent(true)
            .setOngoing(false)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun applyRingerMode(targetRingerMode: Int) {
        val audioManager = getSystemService<AudioManager>() ?: return
        val notificationManager = getSystemService<NotificationManager>() ?: return
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "缺少勿扰模式权限，跳过铃声模式切换：$targetRingerMode")
            return
        }

        val before = audioManager.ringerMode
        // 先经过 NORMAL 再切换到 SILENT，确保内部与外部铃声模式都变为静音。
        if (targetRingerMode == AudioManager.RINGER_MODE_SILENT && before == AudioManager.RINGER_MODE_VIBRATE) {
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        }
        audioManager.ringerMode = targetRingerMode
        val after = audioManager.ringerMode
        Log.i(TAG, "前台服务已切换铃声模式：$before -> $after (目标: $targetRingerMode)")
    }
}
