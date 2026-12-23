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
import kotlinx.coroutines.Job

/**
 * ユーザー操作のひとまとまり（ダイアログを開いてから結果が出るまで）を表すタスク。
 * Activity の作り直しの影響を受けない CoroutineScope の上で動く。
 *
 * タスクごとに ViewModelStore を持つ。[createViewModel] で作った ViewModel は、
 * ダイアログの Content() の中で、標準の `viewModel<T>()` で取り出せる
 * （ホストがダイアログを描くとき、LocalViewModelStoreOwner をこのタスクにするため）。
 */
class UtComposeTask internal constructor(val name: String) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    override val viewModelStore = ViewModelStore()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = UtComposeTaskManager.application?.let { ViewModelProvider.AndroidViewModelFactory.getInstance(it) }
            ?: ViewModelProvider.NewInstanceFactory()

    inline fun <reified T : ViewModel> createViewModel(): T = ViewModelProvider(this)[T::class.java]

    /**
     * ダイアログを表示し、閉じられるまで待つ。
     * @param target どの Activity に出すか。前面のホストがこの条件に合うまで待つ。既定は「どの Activity でもよい」。
     */
    suspend fun <D : UtComposeDialog> showDialog(dialog: D, target: (ComponentActivity) -> Boolean = { true }): D {
        val request = UtDialogRequest(UtComposeTaskManager.nextRequestId(name), this, target, dialog)
        dialog.attach(this)
        UtComposeTaskManager.addRequest(request)
        try {
            dialog.awaitCompletion()
        } finally {
            UtComposeTaskManager.removeRequest(request)
        }
        return dialog
    }

    /**
     * 指定したクラスの Activity が前面に来るのを待って、ダイアログを表示する。
     */
    suspend inline fun <reified A : ComponentActivity, D : UtComposeDialog> showDialogOn(dialog: D): D =
        showDialog(dialog) { it is A }

    /**
     * ActivityResultContract を使って別の画面を開き、結果を待つ。
     * 待っている間に Activity が作り直されても、結果は新しい Activity のホストが受け取る。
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

    suspend fun openDocument(vararg mimeTypes: String): Uri? =
        launchForResult(ActivityResultContracts.OpenDocument(), if (mimeTypes.isEmpty()) arrayOf("*/*") else arrayOf(*mimeTypes))

    internal fun dispose() {
        viewModelStore.clear()
    }

    override fun toString(): String = "UtComposeTask($name)"

    companion object {
        /**
         * タスクを始める。どのスレッドから呼んでもよい。
         * @param allowSequential 同じ名前のタスクが実行中のとき、true なら終わるのを待って始める。false なら何もしない（実行中のタスクの Job を返す）。
         */
        fun launch(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> Unit): Job =
            UtComposeTaskManager.launch(name, allowSequential, block)
    }
}
