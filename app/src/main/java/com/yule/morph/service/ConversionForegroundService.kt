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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.yule.morph.MainActivity
import com.yule.morph.R
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ConversionForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var lastNotifyMs = 0L
    private var lastSignature: String = ""
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat(buildNotification(emptyList()))
        collectJob = serviceScope.launch {
            combine(TaskQueueRepository.tasks, SettingsRepository.liveUpdateEnabled) { list, _ -> list }
                .collect { snapshot -> handleSnapshot(snapshot) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_ALL -> TaskQueueRepository.cancelAll()
        }
        return START_NOT_STICKY
    }

    private fun ensureWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Morph:ConversionActive").apply {
            setReferenceCounted(false)
            runCatching { acquire(30 * 60 * 1000L) }
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun liveStyleEnabled(): Boolean =
        SettingsRepository.liveUpdateEnabled.value && Build.VERSION.SDK_INT >= LIVE_UPDATES_MIN_SDK

    private fun handleSnapshot(snapshot: List<ConversionTask>) {
        val active = snapshot.filter { it.isActive }
        if (active.isEmpty()) {
            releaseWakeLock()
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        ensureWakeLock()

        val live = liveStyleEnabled()
        val running = active.count { it.status == JobStatus.RUNNING }
        val queued = active.count { it.status == JobStatus.QUEUED }
        val singleRunning = active.singleOrNull()?.takeIf { it.status == JobStatus.RUNNING }
        val overallPct = overallPercent(active)
        val signature = buildString {
            append(live).append(':').append(running).append(':').append(queued)
            if (live) {
                append(':').append(overallPct)
            }
            if (singleRunning != null) {
                append(':').append(singleRunning.id)
                append(':').append(singleRunning.indeterminate)
                if (!singleRunning.indeterminate) append(':').append((singleRunning.progress * 100).roundToInt())
            }
        }
        val now = System.currentTimeMillis()
        val minInterval = if (live) 850L else 600L
        if (signature != lastSignature || now - lastNotifyMs >= minInterval) {
            lastSignature = signature
            lastNotifyMs = now
            runCatching { startForegroundCompat(buildNotification(active)) }
        }
    }

    private fun overallPercent(active: List<ConversionTask>): Int {
        if (active.isEmpty()) return 0
        val sum = active.sumOf { task ->
            (if (task.status == JobStatus.RUNNING && !task.indeterminate) task.progress else 0f).toDouble()
        }
        return (sum / active.size * 100.0).roundToInt().coerceIn(0, 100)
    }

    private fun buildNotification(active: List<ConversionTask>): Notification {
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

        val useLive = liveStyleEnabled() && active.isNotEmpty()
        val channelId = if (liveStyleEnabled()) LIVE_CHANNEL_ID else CHANNEL_ID
        val isDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val accentColor = if (isDark) 0xFF80B7FF.toInt() else 0xFF3482FF.toInt()

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_convert)
            .setContentIntent(contentIntent)
            .setColor(accentColor)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        if (active.isEmpty()) {
            return builder
                .setContentTitle("Morph 转换引擎就绪")
                .setContentText("准备处理转换任务")
                .build()
        }

        val running = active.filter { it.status == JobStatus.RUNNING }
        val queuedCount = active.count { it.status == JobStatus.QUEUED }
        val single = active.singleOrNull()?.takeIf { it.status == JobStatus.RUNNING }

        if (useLive) {
            // Live Update (Android 16+): must be ongoing, have contentTitle, non-MIN channel,
            // no custom view, no colorized=true; requests promotion via EXTRA_REQUEST_PROMOTED_ONGOING.
            builder.setRequestPromotedOngoing(true)

            val indeterminate = single?.indeterminate == true
            val pct = if (single != null) {
                if (indeterminate) 0 else (single.progress * 100).roundToInt().coerceIn(0, 100)
            } else {
                overallPercent(active)
            }
            val progressStyle = NotificationCompat.ProgressStyle()
                .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(accentColor)))
                .setStyledByProgress(true)
                .setProgressTrackerIcon(IconCompat.createWithResource(this, R.drawable.ic_stat_convert))
                .setProgressIndeterminate(indeterminate)
                .setProgress(pct)

            val title: String
            val text: String
            val chip: String
            if (single != null) {
                title = single.outputBaseName
                val pctText = if (indeterminate) "正在处理…" else "$pct%"
                text = "${single.mode.label} · $pctText" +
                    if (queuedCount > 0) "（另有 $queuedCount 项排队）" else ""
                chip = if (indeterminate) "转换中" else "$pct%"
            } else {
                title = "Morph 正在转换 ${active.size} 项"
                val sub = running.firstOrNull()?.outputBaseName.orEmpty()
                text = if (sub.isNotBlank()) "$sub 等 · 总进度 $pct%" else "总进度 $pct%"
                chip = "${active.size} 项"
            }

            builder.setStyle(progressStyle)
                .setContentTitle(title)
                .setContentText(text)
                .setShortCriticalText(chip)
                .addAction(0, if (active.size == 1) "取消任务" else "全部取消", cancelIntent)
            return builder.build()
        }

        builder.addAction(0, "全部取消", cancelIntent)
        if (single != null) {
            builder.setContentTitle("正在转换：${single.outputBaseName}")
                .setContentText(if (single.indeterminate) "正在处理…" else "进度 ${(single.progress * 100).roundToInt()}%")
            if (single.indeterminate) {
                builder.setProgress(100, 0, true)
            } else {
                builder.setProgress(100, (single.progress * 100).roundToInt().coerceIn(0, 100), false)
            }
        } else {
            builder.setContentTitle("Morph 正在转换 ${running.size} 项" + if (queuedCount > 0) " · 排队 $queuedCount 项" else "")
                .setContentText("后台离线处理中，点击查看任务详情")
                .setProgress(100, 0, true)
        }
        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val lowChannel = NotificationChannel(
            CHANNEL_ID,
            "格式转换任务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "后台文件转换进度通知（标准样式）"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(lowChannel)

        if (Build.VERSION.SDK_INT >= LIVE_UPDATES_MIN_SDK) {
            val liveChannel = NotificationChannel(
                LIVE_CHANNEL_ID,
                "实时更新转换进度",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Android 实时更新（Live Updates）胶囊与锁屏进度卡片"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(liveChannel)
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            androidx.core.app.ServiceCompat.startForeground(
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
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        releaseWakeLock()
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "morph_conversion_tasks"
        private const val LIVE_CHANNEL_ID = "morph_live_conversion_v1"
        private const val NOTIFICATION_ID = 1001
        private const val LIVE_UPDATES_MIN_SDK = 36
        private const val ACTION_CANCEL_ALL = "com.yule.morph.action.CANCEL_ALL_TASKS"

        fun start(context: Context) {
            val intent = Intent(context, ConversionForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

}
