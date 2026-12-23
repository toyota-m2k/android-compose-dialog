package io.github.toyota32k.compose.dialog

import android.app.Application
import androidx.activity.ComponentActivity
import io.github.toyota32k.logger.UtLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * タスク・ホスト・表示要求を管理する（プロセス全体で 1 つ）。
 */
object UtComposeTaskManager {
    val logger = UtLog("UcTask", null, "io.github.toyota32k.compose.dialog.")

    /**
     * タスクを動かす CoroutineScope。Activity の作り直しの影響を受けない。
     */
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * AndroidViewModel を作るために使う。最初のホストが登録されたときに設定される。
     * ホストより前にタスクで AndroidViewModel を作る場合は、Application.onCreate で設定しておく。
     */
    var application: Application? = null

    // region タスク

    private val runningTasks = mutableMapOf<String, Job>()

    internal fun launch(name: String, allowSequential: Boolean, block: suspend UtComposeTask.() -> Unit): Job {
        synchronized(runningTasks) {
            val prev = runningTasks[name]?.takeIf { it.isActive }
            if (prev != null && !allowSequential) {
                logger.warn("task '$name' is already running.")
                return prev
            }
            val job = scope.launch {
                prev?.join()
                val task = UtComposeTask(name)
                try {
                    task.block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.error(e)
                } finally {
                    task.dispose()
                }
            }
            runningTasks[name] = job
            job.invokeOnCompletion {
                synchronized(runningTasks) {
                    if (runningTasks[name] === job) {
                        runningTasks.remove(name)
                    }
                }
            }
            return job
        }
    }

    fun isRunning(name: String): Boolean = synchronized(runningTasks) { runningTasks[name]?.isActive == true }

    // endregion

    // region ホスト

    internal class HostEntry(val activity: ComponentActivity) {
        override fun toString(): String = "Host(${activity.javaClass.simpleName}@${System.identityHashCode(activity).toString(16)})"
    }

    private val hosts = HostStack<HostEntry>()
    internal val frontHost: StateFlow<HostEntry?> get() = hosts.front

    internal fun bringHostToFront(entry: HostEntry) {
        if (application == null) {
            application = entry.activity.application
        }
        hosts.bringToFront(entry)
        logger.debug("front: $entry")
    }

    internal fun removeHost(entry: HostEntry) {
        hosts.remove(entry)
        logger.debug("removed: $entry  front: ${hosts.front.value}")
    }

    // endregion

    // region 表示要求

    private val idSeed = AtomicLong(0)
    internal fun nextRequestId(taskName: String): String = "$taskName#${idSeed.incrementAndGet()}"

    private val _requests = MutableStateFlow<List<UtRequest>>(emptyList())
    internal val requests: StateFlow<List<UtRequest>> get() = _requests

    internal fun addRequest(request: UtRequest) {
        _requests.update { it + request }
    }

    internal fun removeRequest(request: UtRequest) {
        _requests.update { it - request }
    }

    // endregion
}
