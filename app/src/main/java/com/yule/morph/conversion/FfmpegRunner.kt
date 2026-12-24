@file:OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)

package com.yule.morph.conversion

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

class FfmpegException(val exitCode: Int, message: String) : Exception(message)

object FfmpegRunner {
    const val BINARY_NAME: String = "libffmpeg_exec.so"

    fun resolveBinary(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)

    suspend fun checkAvailable(context: Context): Boolean {
        val bin = resolveBinary(context)
        return bin.isFile && bin.canExecute()
    }

    /**
     * Runs FFmpeg with stdout progress and stderr drained concurrently so pipe buffers never deadlock.
     * Cancelling the coroutine immediately terminates the child process.
     */
    suspend fun run(
        command: List<String>,
        durationUs: Long?,
        onProgress: suspend (Float?) -> Unit
    ) = withContext(Dispatchers.IO) {
        val binary = File(command.first())
        if (!binary.isFile || !binary.canExecute()) {
            throw FfmpegException(-1, "未找到可执行的转换引擎 ${BINARY_NAME}，请安装完整 arm64-v8a 安装包")
        }

        val process = ProcessBuilder(command)
            .redirectErrorStream(false)
            .apply { environment()["LC_ALL"] = "C" }
            .start()
        runCatching { process.outputStream.close() }

        // onCancelling = true fires as soon as the coroutine enters cancelling state, not after children finish.
        val jobHandle = currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true
        ) { cause ->
            if (cause is CancellationException) {
                runCatching { if (process.isAlive) process.destroy() }
                runCatching { process.outputStream.close() }
                runCatching { process.inputStream.close() }
                runCatching { process.errorStream.close() }
            }
        }

        try {
            coroutineScope {
                val stderrDeferred = async(Dispatchers.IO) { readBounded(process.errorStream, 12_000) }
                val stdoutDeferred = async(Dispatchers.IO) {
                    var state = FfmpegProgress()
                    var lastFraction: Float? = null
                    var lastEmitMs = 0L
                    process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEach { line ->
                            state = FfmpegProgressParser.parseLine(line, state)
                            val fraction = FfmpegProgressParser.fraction(durationUs, state.outTimeUs)
                            val now = System.currentTimeMillis()
                            val last = lastFraction
                            val shouldEmit = last == null || fraction == null ||
                                abs(fraction - last) >= 0.005f || now - lastEmitMs >= 250L || state.isEnd
                            if (shouldEmit) {
                                lastFraction = fraction
                                lastEmitMs = now
                                onProgress(fraction)
                            }
                        }
                    }
                }

                val exitCode = runInterruptible(Dispatchers.IO) { process.waitFor() }
                stdoutDeferred.await()
                val stderr = stderrDeferred.await()
                currentCoroutineContext().ensureActive()

                if (exitCode != 0) {
                    val detail = stderr.lines()
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .takeLast(4)
                        .joinToString("；")
                        .take(420)
                    throw FfmpegException(
                        exitCode,
                        if (detail.isBlank()) "FFmpeg 转换失败（退出码 $exitCode）" else "FFmpeg 错误：$detail"
                    )
                }
                onProgress(1f)
            }
        } catch (t: Throwable) {
            currentCoroutineContext().ensureActive()
            throw t
        } finally {
            jobHandle.dispose()
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { if (process.isAlive) process.destroy() }
                runCatching { if (process.isAlive) process.waitFor(300, TimeUnit.MILLISECONDS) }
                runCatching { if (process.isAlive) process.destroyForcibly() }
                runCatching { process.inputStream.close() }
                runCatching { process.errorStream.close() }
                runCatching { process.outputStream.close() }
            }
        }
    }

    private fun readBounded(stream: InputStream, maxChars: Int): String {
        val sb = StringBuilder()
        val buffer = CharArray(2048)
        val reader = stream.bufferedReader(Charsets.UTF_8)
        useReader@ while (true) {
            val read = try {
                reader.read(buffer)
            } catch (_: Exception) {
                break@useReader
            }
            if (read < 0) break@useReader
            sb.append(buffer, 0, read)
            if (sb.length > maxChars * 2) {
                sb.delete(0, sb.length - maxChars)
            }
        }
        return sb.toString().takeLast(maxChars)
    }
}
