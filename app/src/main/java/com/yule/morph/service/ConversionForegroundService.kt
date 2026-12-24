package com.yule.morph.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.annotation.SuppressLint
import android.app.Service
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.yule.morph.MainActivity
import com.yule.morph.R
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.FileActions
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.ui.TabNavigationBus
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
    private var sawActiveTasks = false
    private var lastActiveTaskIds: Set<String> = emptySet()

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
            val finishedIds = lastActiveTaskIds
            val shouldPostResult = sawActiveTasks && finishedIds.isNotEmpty()
            sawActiveTasks = false
            lastActiveTaskIds = emptySet()
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (shouldPostResult) {
                postCompletionNotification(snapshot.filter { it.id in finishedIds })
            }
            stopSelf()
            return
        }
        sawActiveTasks = true
        lastActiveTaskIds = active.map { it.id }.toSet()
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

    /**
     * Posts a non-promoted completion card that retains ProgressStyle visual continuity.
     * It is non-ongoing (not stuck in status-bar live updates), stays in the shade until dismissed,
     * and opens the Tasks tab (or directly opens the file for a single successful item).
     */
    @SuppressLint("MissingPermission")
    private fun postCompletionNotification(finished: List<ConversionTask>) {
        if (finished.isEmpty()) return
        val succeeded = finished.count { it.status == JobStatus.SUCCEEDED }
        val failed = finished.count { it.status == JobStatus.FAILED }
        val cancelled = finished.count { it.status == JobStatus.CANCELLED }
        // Pure user cancellation: user already knows, don't post another banner.
        if (succeeded == 0 && failed == 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val isDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val successColor = if (isDark) 0xFF66BB6A.toInt() else 0xFF2E7D32.toInt()
        val errorColor = if (isDark) 0xFFEF9A9A.toInt() else 0xFFC62828.toInt()
        val barColor = if (succeeded > 0) successColor else errorColor

        val progressStyle = NotificationCompat.ProgressStyle()
            .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100).setColor(barColor)))
            .setStyledByProgress(true)
            .setProgressEndIcon(IconCompat.createWithResource(this, R.drawable.ic_stat_convert))
            .setProgressIndeterminate(false)
            .setProgress(100)

        val openTasksIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                putExtra(TabNavigationBus.EXTRA_OPEN_TASKS, true)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val singleSuccess = finished.singleOrNull()?.takeIf { it.status == JobStatus.SUCCEEDED }
        val title: String
        val text: String
        when {
            failed == 0 && finished.size == 1 && singleSuccess != null -> {
                title = "转换完成"
                val sizeText = singleSuccess.outputSizeBytes?.let { FileActions.formatBytes(it) }
                text = singleSuccess.outputBaseName + if (sizeText != null) "（$sizeText）" else ""
            }
            failed == 0 -> {
                title = "已完成 $succeeded 项转换"
                text = finished.take(2).joinToString("、") { it.outputBaseName } +
                    if (finished.size > 2) " 等，点击查看结果" else "，点击查看结果"
            }
            succeeded == 0 -> {
                title = "转换失败（${failed} 项）"
                text = finished.firstNotNullOfOrNull { it.errorMessage }?.take(80) ?: "点击查看失败详情"
            }
            else -> {
                title = "已完成 $succeeded 项 · 失败 $failed 项"
                text = finished.firstNotNullOfOrNull { it.errorMessage }?.take(80) ?: "点击查看任务详情"
            }
        }

        val builder = NotificationCompat.Builder(this, RESULT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_convert)
            .setColor(barColor)
            .setStyle(progressStyle)
            .setRequestPromotedOngoing(false)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openTasksIntent)

        val singleOpenIntent = singleSuccess?.let { task -> FileActions.buildOpenIntent(this, task) }
        if (singleOpenIntent != null) {
            val openFilePending = PendingIntent.getActivity(
                this,
                3,
                singleOpenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "打开文件", openFilePending)
        }
        builder.addAction(0, "查看任务", openTasksIntent)

        runCatching { NotificationManagerCompat.from(this).notify(RESULT_NOTIFICATION_ID, builder.build()) }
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

        val resultChannel = NotificationChannel(
            RESULT_CHANNEL_ID,
            "转换完成结果",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "任务完成或部分失败时的结果提醒（默认提示音，可在系统设置中调整）"
            setShowBadge(false)
        }
        manager.createNotificationChannel(resultChannel)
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
        private const val RESULT_NOTIFICATION_ID = 1002
        private const val RESULT_CHANNEL_ID = "morph_conversion_results"
        private const val LIVE_UPDATES_MIN_SDK = 36
        private const val ACTION_CANCEL_ALL = "com.yule.morph.action.CANCEL_ALL_TASKS"

        fun start(context: Context) {
            val intent = Intent(context, ConversionForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

}
