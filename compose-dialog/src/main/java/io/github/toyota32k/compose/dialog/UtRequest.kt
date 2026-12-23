package io.github.toyota32k.compose.dialog

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CompletableDeferred

/**
 * タスクからホストへの要求（ダイアログの表示、ActivityResult の取得）。
 * 要求はタスク側（メモリ上）にあるので、Activity が作り直されても失われない。
 */
internal sealed class UtRequest(
    val id: String,
    val task: UtComposeTask,
    val target: (ComponentActivity) -> Boolean,
)

internal class UtDialogRequest(
    id: String,
    task: UtComposeTask,
    target: (ComponentActivity) -> Boolean,
    val dialog: UtComposeDialog,
) : UtRequest(id, task, target)

internal class UtActivityResultRequest<I, O>(
    id: String,
    task: UtComposeTask,
    target: (ComponentActivity) -> Boolean,
    internal val contract: ActivityResultContract<I, O>,
    internal val input: I,
) : UtRequest(id, task, target) {
    val result = CompletableDeferred<O>()

    /**
     * 起動済みか。Activity が作り直されたあとに、もう一度起動しないため。
     */
    private var launched = false

    /**
     * いま結果を受け取る役のホスト。作り直されたら新しいホストに替わる。
     * このホストの Activity が（作り直しではなく）終了したら、結果は届かないので要求を失敗させる。
     */
    var launchedBy: Any? = null
        internal set

    fun fail(e: Throwable) {
        result.completeExceptionally(e)
    }

    /**
     * ホストの中で呼ぶ。
     * rememberLauncherForActivityResult は、登録のキーを rememberSaveable で保存するので、
     * Activity が作り直されても同じキーで登録し直され、作り直しの間に届いた結果を受け取れる。
     */
    @Composable
    fun Launcher(host: Any) {
        val launcher = rememberLauncherForActivityResult(contract) { result.complete(it) }
        LaunchedEffect(this, host) {
            launchedBy = host
            if (!launched) {
                launched = true
                launcher.launch(input)
            }
        }
    }
}
