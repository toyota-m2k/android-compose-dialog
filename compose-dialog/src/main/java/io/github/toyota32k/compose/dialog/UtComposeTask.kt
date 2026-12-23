package io.github.toyota32k.compose.dialog

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * ユーザー操作のひとまとまり（ダイアログを開いてから結果が出るまで）を表すタスク。
 * Activity の作り直しの影響を受けない CoroutineScope の上で動く。
 *
 * タスクごとに ViewModelStore を持つ。[createViewModel] で作った ViewModel は、
 * ダイアログの Content() の中で、標準の `viewModel<T>()` で取り出せる
 * （ホストがダイアログを描くとき、LocalViewModelStoreOwner をこのタスクにするため）。
 */
class UtComposeTask internal constructor(
    val name: String,
    val parent: UtComposeTask?,
    /** このタスクの Job。キャンセルすると、表示中のダイアログやサブタスクも終わる。 */
    val job: Job,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {

    // region ViewModel

    override val viewModelStore = ViewModelStore()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory = TaskViewModelFactory(this)

    inline fun <reified T : ViewModel> createViewModel(): T = ViewModelProvider(this)[T::class.java]

    /**
     * 基本は AndroidViewModelFactory（Application が分からないときは NewInstanceFactory）で作り、
     * [UtComposeTaskViewModel] なら作ったタスクを結び付ける。
     * `createViewModel()` と、ダイアログの中の `viewModel()` の両方がこれを使う。
     */
    private class TaskViewModelFactory(private val task: UtComposeTask) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val app = UtComposeTaskManager.application
            val base = if (app != null) ViewModelProvider.AndroidViewModelFactory.getInstance(app) else ViewModelProvider.NewInstanceFactory()
            val vm = base.create(modelClass, extras)
            (vm as? UtComposeTaskViewModel)?.attachTask(task)
            return vm
        }
    }

    // endregion

    // region サブタスク

    private val subTaskSeed = AtomicInteger(0)
    private fun nextSubTaskName() = "$name#${subTaskSeed.incrementAndGet()}"

    /**
     * サブタスクを始める（終わるのを待たない）。
     * ダイアログのボタンや ViewModel から、メッセージボックスや別のダイアログを開くときに使う。
     * サブタスクはこのタスクの子なので、このタスクがキャンセルされると一緒に終わる。
     * また、このタスクはサブタスクが終わるまで完了しない。
     */
    fun launchSubTask(block: suspend UtComposeTask.() -> Unit): Job {
        val subName = nextSubTaskName()
        return UtComposeTaskManager.scope.launch(job) {
            UtComposeTaskManager.runTask(subName, this@UtComposeTask) {
                try {
                    block()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    UtComposeTaskManager.logger.error(e)
                }
            }
        }
    }

    /**
     * サブタスクを動かし、終わるのを待って結果を返す。
     * 呼び出したコルーチンの中で動くので、タスクのコルーチン（またはその中から呼ばれる confirmToCompletePositive など）から呼ぶこと。
     * Composable の rememberCoroutineScope から呼ぶと、回転で一緒にキャンセルされる。
     */
    suspend fun <T> awaitSubTask(block: suspend UtComposeTask.() -> T): T = coroutineScope {
        UtComposeTaskManager.runTask(nextSubTaskName(), this@UtComposeTask, block)
    }

    // endregion

    // region ダイアログ

    /**
     * ダイアログを表示し、閉じられるまで待つ。
     * @param target どの Activity に出すか。前面のホストがこの条件に合うまで待つ。既定は「どの Activity でもよい」。
     */
    suspend fun <D : UtComposeDialog> showDialog(dialog: D, target: (ComponentActivity) -> Boolean = { true }): D {
        val request = UtDialogRequest(UtComposeTaskManager.nextRequestId(name), this, target, dialog)
        dialog.attach(this)
        // 親 = いま一番上に表示されているダイアログ
        val parent = UtComposeTaskManager.topDialog()
        val option = dialog.parentVisibilityOption
        if (parent != null && option != UtComposeDialog.ParentVisibilityOption.NONE) {
            parent.hiddenByChild = true
        }
        UtComposeTaskManager.addRequest(request)
        try {
            dialog.awaitCompletion()
            // フェードアウトが終わってから、表示要求を外す（外すと描画が消えるため）
            dialog.awaitFadeOut()
        } finally {
            UtComposeTaskManager.removeRequest(request)
            if (parent != null && shouldShowParent(option, dialog.status)) {
                parent.hiddenByChild = false
            }
        }
        return dialog
    }

    private fun shouldShowParent(option: UtComposeDialog.ParentVisibilityOption, status: UtComposeDialog.Status): Boolean =
        when (option) {
            UtComposeDialog.ParentVisibilityOption.NONE -> false
            UtComposeDialog.ParentVisibilityOption.HIDE_AND_SHOW -> true
            // キャンセル（タスクのキャンセルで UNKNOWN のまま閉じた場合を含む）は NEGATIVE 扱い
            UtComposeDialog.ParentVisibilityOption.HIDE_AND_SHOW_ON_NEGATIVE -> !status.positive
            UtComposeDialog.ParentVisibilityOption.HIDE_AND_SHOW_ON_POSITIVE -> status.positive
            UtComposeDialog.ParentVisibilityOption.HIDE_AND_LEAVE_IT -> false
        }

    /**
     * 指定したクラスの Activity が前面に来るのを待って、ダイアログを表示する。
     */
    suspend inline fun <reified A : ComponentActivity, D : UtComposeDialog> showDialogOn(dialog: D): D =
        showDialog(dialog) { it is A }

    // endregion

    // region ActivityResult

    /**
     * ActivityResultContract を使って別の画面を開き、結果を待つ。
     * 待っている間に Activity が作り直されても、結果は新しい Activity のホストが受け取る。
     * 結果を受け取るはずの Activity が（作り直しではなく）終了した場合は、[UtActivityResultLostException] を投げる。
     */
    suspend fun <I, O> launchForResult(
        contract: ActivityResultContract<I, O>,
        input: I,
        target: (ComponentActivity) -> Boolean = { true },
    ): O {
        val request = UtActivityResultRequest(UtComposeTaskManager.nextRequestId(name), this, target, contract, input)
        UtComposeTaskManager.addRequest(request)
        try {
            return request.result.await()
        } finally {
            UtComposeTaskManager.removeRequest(request)
        }
    }

    /**
     * ファイルを開く。キャンセルされたら null。
     */
    suspend fun openDocument(vararg mimeTypes: String): Uri? =
        launchForResult(ActivityResultContracts.OpenDocument(), if (mimeTypes.isEmpty()) arrayOf("*/*") else arrayOf(*mimeTypes))

    // endregion

    internal fun dispose() {
        viewModelStore.clear()
    }

    override fun toString(): String = "UtComposeTask($name)"

    companion object {
        /**
         * タスクを始める（終わるのを待たない）。どのスレッドから呼んでもよい。
         * @param allowSequential 同じ名前のタスクが実行中のとき、true なら終わるのを待って始める。
         *   false なら何もせず、実行中のタスクの Job を返す（ボタンの連打で同じダイアログが重ならないように）。
         */
        fun launch(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> Unit): Job =
            UtComposeTaskManager.launch(name, allowSequential, block)

        /**
         * タスクを始めて、終わるのを待って結果を返す。
         * 待っている側がキャンセルされても、タスクは続く（結果は捨てられる）。
         * @throws UtTaskBusyException 同じ名前のタスクが実行中で、allowSequential が false のとき
         */
        suspend fun <T> awaitResult(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> T): T =
            UtComposeTaskManager.async(name, allowSequential, block).await()
    }
}

/**
 * タスクに結び付く ViewModel の基底クラス。
 * タスクの中の `createViewModel()` や、ダイアログの中の `viewModel()` で作ると、[task] が設定される。
 * ダイアログのボタンなどから、メッセージボックスや別のダイアログを開くときに [launchSubTask] を使う。
 */
open class UtComposeTaskViewModel : ViewModel() {
    lateinit var task: UtComposeTask
        private set

    internal fun attachTask(task: UtComposeTask) {
        this.task = task
    }

    fun launchSubTask(block: suspend UtComposeTask.() -> Unit): Job = task.launchSubTask(block)
}

/**
 * ActivityResult の結果を受け取るはずの Activity が終了し、結果を受け取れなくなった。
 */
class UtActivityResultLostException(taskName: String) : IllegalStateException("activity result for task '$taskName' was lost because the activity finished.")
