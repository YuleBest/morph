package com.yule.morph.job

import android.content.Context
import android.content.Intent
import android.util.Log
import com.yule.morph.data.SettingsRepository
import com.yule.morph.service.ConversionForegroundService
import com.yule.morph.storage.JobWorkspace
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

object TaskQueueRepository {
    private const val TAG = "MorphTaskQueue"
    private const val HISTORY_FILE = "morph_tasks.json"
    private const val MAX_PERSISTED_INACTIVE = 200

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var appContext: Context
    @Volatile private var initialized = false

    private val _tasks = MutableStateFlow<List<ConversionTask>>(emptyList())
    val tasks: StateFlow<List<ConversionTask>> = _tasks.asStateFlow()

    private val schedulerContext = Dispatchers.IO.limitedParallelism(1)
    private val schedulerScope = CoroutineScope(SupervisorJob() + schedulerContext)
    private val scheduleSignal = Channel<Unit>(Channel.CONFLATED)

    // Accessed only on schedulerContext.
    private val activeJobs = mutableMapOf<String, Job>()
    private val activeEpochs = ConcurrentHashMap<String, Long>()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        JobWorkspace.cleanAllWorkDirs(appContext)
        _tasks.value = loadPersisted().map { task ->
            if (task.status == JobStatus.RUNNING) {
                task.copy(status = JobStatus.QUEUED, progress = 0f, indeterminate = false)
            } else {
                task
            }
        }
        initialized = true
        schedulerScope.launch {
            for (ignored in scheduleSignal) {
                drainQueue()
            }
        }
        schedulerScope.launch {
            scheduleSignal.send(Unit)
            if (_tasks.value.any { it.status == JobStatus.QUEUED }) {
                ensureForegroundService()
            }
        }
    }

    fun enqueue(newTasks: List<ConversionTask>) {
        if (newTasks.isEmpty()) return
        checkInitialized()
        newTasks.forEach { task ->
            task.inputs.forEach { input ->
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        android.net.Uri.parse(input.uri),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
        schedulerScope.launch {
            _tasks.update { incoming -> trimTaskHistory(incoming + newTasks, MAX_PERSISTED_INACTIVE) }
            persistNow()
            ensureForegroundService()
            scheduleSignal.trySend(Unit)
        }
    }

    fun cancelTask(taskId: String) {
        checkInitialized()
        schedulerScope.launch {
            val target = _tasks.value.firstOrNull { it.id == taskId } ?: return@launch
            when (target.status) {
                JobStatus.QUEUED -> {
                    updateTask(taskId) {
                        it.copy(status = JobStatus.CANCELLED, finishedAt = System.currentTimeMillis())
                    }
                    persistNow()
                }
                JobStatus.RUNNING -> {
                    // Reflect cancellation immediately in UI and notification, then cancel the coroutine.
                    updateTask(taskId) {
                        it.copy(status = JobStatus.CANCELLED, indeterminate = false, finishedAt = System.currentTimeMillis())
                    }
                    persistNow()
                    activeJobs[taskId]?.cancel(CancellationException("用户取消"))
                }
                else -> Unit
            }
            scheduleSignal.trySend(Unit)
        }
    }

    fun cancelAll() {
        checkInitialized()
        schedulerScope.launch {
            val now = System.currentTimeMillis()
            _tasks.update { list ->
                list.map { t ->
                    if (t.status == JobStatus.QUEUED || t.status == JobStatus.RUNNING) {
                        t.copy(status = JobStatus.CANCELLED, indeterminate = false, finishedAt = now)
                    } else {
                        t
                    }
                }
            }
            persistNow()
            activeJobs.values.forEach { it.cancel(CancellationException("用户取消全部")) }
            scheduleSignal.trySend(Unit)
        }
    }

    fun retryTask(taskId: String) {
        checkInitialized()
        schedulerScope.launch {
            updateTask(taskId) { t ->
                if (!t.canRetry) {
                    t
                } else {
                    t.copy(
                        status = JobStatus.QUEUED,
                        progress = 0f,
                        indeterminate = false,
                        errorMessage = null,
                        outputUri = null,
                        outputDisplayPath = null,
                        outputSizeBytes = null,
                        finishedAt = null
                    )
                }
            }
            persistNow()
            ensureForegroundService()
            scheduleSignal.trySend(Unit)
        }
    }

    fun removeTask(taskId: String) {
        checkInitialized()
        schedulerScope.launch {
            val target = _tasks.value.firstOrNull { it.id == taskId } ?: return@launch
            if (target.isActive) {
                activeJobs[taskId]?.cancel(CancellationException("任务已移除"))
                _tasks.update { list -> list.filterNot { it.id == taskId } }
            } else {
                _tasks.update { list -> list.filterNot { it.id == taskId } }
            }
            persistNow()
            scheduleSignal.trySend(Unit)
        }
    }

    fun clearFinished() {
        checkInitialized()
        schedulerScope.launch {
            _tasks.update { list -> list.filter { it.isActive } }
            persistNow()
            scheduleSignal.trySend(Unit)
        }
    }

    private fun checkInitialized() {
        if (!initialized) error("TaskQueueRepository.init() must be called first")
    }

    private fun drainQueue() {
        val maxConcurrent = SettingsRepository.taskConcurrency.value.coerceIn(1, 8)
        while (activeJobs.size < maxConcurrent) {
            val next = _tasks.value
                .filter { it.status == JobStatus.QUEUED }
                .minByOrNull { it.createdAt } ?: break

            // Mark RUNNING synchronously on schedulerContext before launching so it cannot be picked twice.
            updateTask(next.id) {
                it.copy(status = JobStatus.RUNNING, progress = 0f, indeterminate = false, errorMessage = null)
            }
            val epoch = (activeEpochs[next.id] ?: 0L) + 1L
            activeEpochs[next.id] = epoch
            val job = schedulerScope.launch(Dispatchers.IO) {
                executeTask(next.id, epoch)
            }
            activeJobs[next.id] = job
            job.invokeOnCompletion {
                schedulerScope.launch {
                    activeJobs.remove(next.id)
                    scheduleSignal.trySend(Unit)
                }
            }
        }
    }

    private suspend fun executeTask(taskId: String, epoch: Long) {
        val snapshot = _tasks.value.firstOrNull { it.id == taskId } ?: return
        val context = appContext
        try {
            currentCoroutineContext().ensureActive()
            ensureForegroundService()
            val saved = ConversionExecutor.execute(context, snapshot) { fraction ->
                updateProgressIfCurrent(taskId, epoch, fraction)
            }
            // Never report success if cancelled during or right at the end of execution.
            currentCoroutineContext().ensureActive()
            updateTaskIfCurrent(taskId, epoch) {
                if (it.status != JobStatus.RUNNING) it else it.copy(
                    status = JobStatus.SUCCEEDED,
                    progress = 1f,
                    indeterminate = false,
                    errorMessage = null,
                    outputUri = saved.uri,
                    outputDisplayPath = saved.displayPath,
                    outputSizeBytes = saved.sizeBytes,
                    finishedAt = System.currentTimeMillis(),
                    outputFiles = OutputFileHelper.fromSavedOutputs(saved, it.outputBaseName, OutputFileHelper.fallbackExtForTask(it))
                )
            }
        } catch (ce: CancellationException) {
            markCancelledIfCurrent(taskId, epoch)
            withContext(NonCancellable + Dispatchers.IO) { persistNow() }
            throw ce
        } catch (t: Throwable) {
            // Killing FFmpeg mid-pipe can surface as IOException / stream closed instead of CancellationException.
            if (!currentCoroutineContext().job.isActive) {
                markCancelledIfCurrent(taskId, epoch)
                withContext(NonCancellable + Dispatchers.IO) { persistNow() }
                throw CancellationException("任务已取消").apply { initCause(t) }
            }
            val msg = t.describeRootFailure()
            updateTaskIfCurrent(taskId, epoch) {
                if (it.status != JobStatus.RUNNING) it else it.copy(
                    status = JobStatus.FAILED,
                    errorMessage = msg,
                    finishedAt = System.currentTimeMillis()
                )
            }
        } finally {
            runCatching { persistNow() }
        }
    }

    private fun markCancelledIfCurrent(taskId: String, epoch: Long) {
        updateTaskIfCurrent(taskId, epoch) {
            if (it.status == JobStatus.RUNNING) {
                it.copy(status = JobStatus.CANCELLED, indeterminate = false, finishedAt = System.currentTimeMillis())
            } else it
        }
    }

    private fun updateTaskIfCurrent(taskId: String, epoch: Long, transform: (ConversionTask) -> ConversionTask) {
        if (activeEpochs[taskId] != epoch) return
        updateTask(taskId, transform)
    }

    private fun updateProgressIfCurrent(taskId: String, epoch: Long, fraction: Float?) {
        if (activeEpochs[taskId] != epoch) return
        updateProgress(taskId, fraction)
    }

    private fun updateProgress(taskId: String, fraction: Float?) {
        _tasks.update { list ->
            list.map { t ->
                if (t.id != taskId) {
                    t
                } else if (fraction == null) {
                    if (t.indeterminate) t else t.copy(indeterminate = true)
                } else {
                    t.copy(progress = fraction.coerceIn(0f, 1f), indeterminate = false)
                }
            }
        }
    }

    private fun updateTask(taskId: String, transform: (ConversionTask) -> ConversionTask) {
        _tasks.update { list -> list.map { if (it.id == taskId) transform(it) else it } }
    }

    /** Updates task output metadata after an Agent rename operation and persists history. */
    fun updateTaskOutputAfterRename(
        taskId: String,
        oldUri: String,
        newUri: String,
        newName: String,
        newDisplayPath: String,
        newBaseName: String,
        newSizeBytes: Long
    ) {
        updateTask(taskId) { t ->
            val single = t.outputFiles.size <= 1
            val updatedFiles = t.outputFiles.map { f ->
                if (f.uri == oldUri || single) {
                    f.copy(
                        uri = newUri,
                        name = newName,
                        displayPath = newDisplayPath,
                        sizeBytes = if (newSizeBytes >= 0) newSizeBytes else f.sizeBytes
                    )
                } else f
            }
            val mainAffected = single || t.outputUri == oldUri
            t.copy(
                outputFiles = updatedFiles,
                outputBaseName = if (mainAffected) newBaseName else t.outputBaseName,
                outputUri = if (mainAffected) newUri else t.outputUri,
                outputDisplayPath = if (mainAffected) newDisplayPath else t.outputDisplayPath,
                outputSizeBytes = if (single && newSizeBytes >= 0) newSizeBytes else t.outputSizeBytes
            )
        }
        persistNow()
    }

    private fun persistNow() {
        if (!initialized) return
        runCatching {
            val snapshot = trimTaskHistory(_tasks.value, MAX_PERSISTED_INACTIVE)
            val text = json.encodeToString(snapshot)
            val target = File(appContext.filesDir, HISTORY_FILE)
            val tmp = File(appContext.filesDir, "$HISTORY_FILE.tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "Failed to persist task history", it) }
    }

    private fun loadPersisted(): List<ConversionTask> {
        val file = File(appContext.filesDir, HISTORY_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<ConversionTask>>(file.readText(Charsets.UTF_8))
        }.getOrElse {
            Log.w(TAG, "Failed to parse task history", it)
            emptyList()
        }
    }

    private fun ensureForegroundService() {
        runCatching { ConversionForegroundService.start(appContext) }
            .onFailure { Log.w(TAG, "Unable to start foreground service now", it) }
    }
}
