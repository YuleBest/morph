package com.yule.morph.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yule.morph.MainActivity
import com.yule.morph.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Keeps the BYOK model loop alive briefly in background while waiting for the model or local tools,
 * so returning from another app still delivers the final agent answer.
 */
class AgentRunForegroundService : Service() {
    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat(buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val remaining = activeCount.updateAndGet { (it - 1).coerceAtLeast(0) }
            if (remaining == 0) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } else {
            activeCount.incrementAndGet()
            startForegroundCompat(buildNotification())
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeCount.set(0)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this, 1021, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_convert)
            .setContentTitle("Morph AI 正在处理请求")
            .setContentText("正在本地编排工具与模型对话，完成后自动关闭此通知")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(pi)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, "AI 助手后台运行", NotificationManager.IMPORTANCE_LOW).apply {
            description = "AI 助手调用模型与工具时的后台保活提示"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    @androidx.annotation.RequiresApi(35)
    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    companion object {
        private const val CHANNEL_ID = "morph_agent_run"
        private const val NOTIF_ID = 1006
        private const val ACTION_START = "com.yule.morph.agent.action.RUN_START"
        private const val ACTION_STOP = "com.yule.morph.agent.action.RUN_STOP"
        private val activeCount = AtomicInteger(0)

        fun acquire(context: Context) {
            activeCount.incrementAndGet()
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, AgentRunForegroundService::class.java).setAction(ACTION_START)
                )
            }.onFailure {
                // Counter already incremented; revert to keep accounting consistent if system rejects start.
                activeCount.updateAndGet { c -> (c - 1).coerceAtLeast(0) }
            }
        }

        fun release(context: Context) {
            val c = context.applicationContext
            runCatching {
                c.startService(Intent(c, AgentRunForegroundService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
