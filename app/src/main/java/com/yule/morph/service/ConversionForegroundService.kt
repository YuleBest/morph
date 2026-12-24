package com.yule.morph.service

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
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ConversionForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var lastNotifyMs = 0L
    private var lastSignature: String = ""

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat(buildNotification(emptyList()))
        collectJob = serviceScope.launch {
            TaskQueueRepository.tasks.collect { snapshot ->
                handleSnapshot(snapshot)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_ALL -> TaskQueueRepository.cancelAll()
        }
        return START_NOT_STICKY
    }

    private fun handleSnapshot(snapshot: List<com.yule.morph.job.ConversionTask>) {
        val active = snapshot.filter { it.isActive }
        if (active.isEmpty()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val running = active.count { it.status == JobStatus.RUNNING }
        val queued = active.count { it.status == JobStatus.QUEUED }
        val singleRunning = active.singleOrNull()?.takeIf { it.status == JobStatus.RUNNING }
        val signature = buildString {
            append(running).append(':').append(queued)
            if (singleRunning != null) {
                append(':').append(singleRunning.id)
                append(':').append(singleRunning.indeterminate)
                if (!singleRunning.indeterminate) append(':').append((singleRunning.progress * 100).roundToInt())
            }
        }
        val now = System.currentTimeMillis()
        if (signature != lastSignature || now - lastNotifyMs >= 600L) {
            lastSignature = signature
            lastNotifyMs = now
            runCatching { startForegroundCompat(buildNotification(active)) }
        }
    }

    private fun buildNotification(active: List<com.yule.morph.job.ConversionTask>): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ConversionForegroundService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_convert)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(0, "全部取消", cancelIntent)

        if (active.isEmpty()) {
            builder.setContentTitle("Morph 转换引擎就绪").setContentText("准备处理转换任务")
            return builder.build()
        }

        val running = active.filter { it.status == JobStatus.RUNNING }
        val queuedCount = active.count { it.status == JobStatus.QUEUED }
        val single = running.singleOrNull()
        if (active.size == 1 && single != null) {
            builder.setContentTitle("正在转换：${single.outputBaseName}")
                .setContentText(if (single.indeterminate) "正在处理…" else "进度 ${(single.progress * 100).roundToInt()}%")
            if (single.indeterminate) {
                builder.setProgress(100, 0, true)
            } else {
                builder.setProgress(100, (single.progress * 100).roundToInt().coerceIn(0, 100), false)
            }
        } else {
            builder.setContentTitle("Morph 正在转换 $running 项" + if (queuedCount > 0) " · 排队 $queuedCount 项" else "")
                .setContentText("后台离线处理中，点击查看任务详情")
                .setProgress(100, 0, true)
        }
        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "格式转换任务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "后台文件转换进度通知"
            setShowBadge(false)
        }
        manager?.createNotificationChannel(channel)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @androidx.annotation.RequiresApi(35)
    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "morph_conversion_tasks"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_CANCEL_ALL = "com.yule.morph.action.CANCEL_ALL_TASKS"

        fun start(context: Context) {
            val intent = Intent(context, ConversionForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
