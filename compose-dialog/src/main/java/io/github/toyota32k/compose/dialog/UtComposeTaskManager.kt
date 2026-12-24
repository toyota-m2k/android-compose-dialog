package io.github.toyota32k.compose.dialog

import android.app.Application
import androidx.activity.ComponentActivity
import io.github.toyota32k.logger.UtLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * 同じ名前のタスクが実行中のため、タスクを始められなかった。
 */
class UtTaskBusyException(val taskName: String) : IllegalStateException("task '$taskName' is already running.")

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

    /**
     * タスクを始める。
     * - 同じ名前のタスクが実行中のとき、allowSequential なら終わるのを待って始める。そうでなければ何もせず、実行中のタスクの Job を返す。
     * - タスクの中で起きた例外は、ログに出して捨てる（アプリを落とさない）。
     */
    internal fun launch(name: String, allowSequential: Boolean, block: suspend UtComposeTask.() -> Unit): Job {
        synchronized(runningTasks) {
            val prev = runningTasks[name]?.takeIf { it.isActive }
            if (prev != null && !allowSequential) {
                logger.warn("task '$name' is already running.")
                return prev
            }
            val job = scope.launch {
                prev?.join()
                runTask(name, null) {
                    try {
                        block()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        logger.error(e)
                    }
                }
            }
            register(name, job)
            return job
        }
    }

    /**
     * タスクを始めて、その結果を返す Deferred を返す。
     * - 同じ名前のタスクが実行中で allowSequential でないときは、[UtTaskBusyException] で失敗する Deferred を返す。
     * - タスクの中で起きた例外は Deferred に入る（await した側に投げられる）。
     * - await している側がキャンセルされても、タスクは続く。
     */
    internal fun <T> async(name: String, allowSequential: Boolean, block: suspend UtComposeTask.() -> T): Deferred<T> {
        synchronized(runningTasks) {
            val prev = runningTasks[name]?.takeIf { it.isActive }
            if (prev != null && !allowSequential) {
                logger.warn("task '$name' is already running.")
                return kotlinx.coroutines.CompletableDeferred<T>().apply { completeExceptionally(UtTaskBusyException(name)) }
            }
            val deferred = scope.async {
                prev?.join()
                runTask(name, null, block)
            }
            register(name, deferred)
            return deferred
        }
    }

    private fun register(name: String, job: Job) {
        runningTasks[name] = job
        job.invokeOnCompletion {
            synchronized(runningTasks) {
                if (runningTasks[name] === job) {
                    runningTasks.remove(name)
                }
            }
        }
    }

    /**
     * 呼び出したコルーチンの中でタスク（またはサブタスク）を動かす。
     * ViewModelStore は、タスクの Job が子（launchSubTask で始めたサブタスク）を含めて終わったときに片付ける。
     */
    internal suspend fun <T> runTask(name: String, parent: UtComposeTask?, block: suspend UtComposeTask.() -> T): T {
        val job = kotlin.coroutines.coroutineContext.job
        val task = UtComposeTask(name, parent, job)
        job.invokeOnCompletion { task.dispose() }
        logger.debug("task started: $name")
        try {
            return task.block()
        } finally {
            logger.debug("task finished: $name")
        }
    }

    fun isRunning(name: String): Boolean = synchronized(runningTasks) { runningTasks[name]?.isActive == true }

    /**
     * 実行中のタスクをキャンセルする。表示中のダイアログは閉じられる。
     */
    fun cancel(name: String) {
        synchronized(runningTasks) { runningTasks[name] }?.cancel()
    }

    // endregion

    // region ホスト

    /**
     * @param id Activity が作り直されても変わらない、ホストの ID。作り直されたホストが、前のホストが起動した ActivityResult を引き継ぐために使う。
     */
    internal class HostEntry(val activity: ComponentActivity, val id: String) {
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

    /**
     * ホストを外す。
     * @param finishing Activity が作り直しではなく終了するとき true。
     *   そのホストが起動した ActivityResult の要求は、結果を受け取る先がなくなるので失敗させる（待ち続けないように）。
     */
    internal fun removeHost(entry: HostEntry, finishing: Boolean) {
        hosts.remove(entry)
        logger.debug("removed: $entry (finishing=$finishing)  front: ${hosts.front.value}")
        if (finishing) {
            failResultRequestsLaunchedBy(entry.id)
        }
    }

    internal fun failResultRequestsLaunchedBy(hostId: Any) {
        _requests.value
            .filterIsInstance<UtActivityResultRequest<*, *>>()
            .filter { it.launchedBy == hostId }
            .forEach { it.fail(UtActivityResultLostException(it.task.name)) }
    }

    // endregion

    // region 表示要求

    private val idSeed = AtomicLong(0)
    internal fun nextRequestId(taskName: String): String = "$taskName#${idSeed.incrementAndGet()}"

    private val _requests = MutableStateFlow<List<UtRequest>>(emptyList())
    internal val requests: StateFlow<List<UtRequest>> get() = _requests

    internal fun addRequest(request: UtRequest) {
        _requests.update { it + request }
        val front = hosts.front.value
        if (front == null) {
            logger.warn("no dialog host is available. '${request.id}' waits until a host comes to front.")
        } else if (!request.target(front.activity)) {
            logger.info("'${request.id}' waits until a matching host comes to front.")
        }
    }

    internal fun removeRequest(request: UtRequest) {
        _requests.update { it - request }
    }

    /**
     * いま一番上に表示されている（閉じていない）ダイアログ。子ダイアログの「親」になる。
     */
    internal fun topDialog(): UtComposeDialog? =
        _requests.value.lastOrNull { it is UtDialogRequest && !it.dialog.status.finished }?.let { (it as UtDialogRequest).dialog }

    // endregion
}
