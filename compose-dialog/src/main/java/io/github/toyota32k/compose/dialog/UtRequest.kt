package io.github.toyota32k.compose.dialog

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import java.util.UUID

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
     * ActivityResultRegistry に登録するキー。
     * プロセスが作り直されたあとに、前のプロセスで残った結果を受け取らないよう、連番の id ではなく UUID にする。
     */
    private val registryKey = "ucd-${UUID.randomUUID()}"

    /**
     * 起動済みか。Activity が作り直されたあとに、もう一度起動しないため。
     */
    private var launched = false

    /**
     * 起動して結果を受け取る役のホストの ID（UtComposeTaskManager.HostEntry.id）。まだ決まっていなければ null。
     *
     * - 結果は起動した Activity に届くので、一度決めたら、前面のホストが替わっても変えない。
     * - ID は Activity が作り直されても同じなので、作り直されたホストがそのまま引き継ぐ。
     * - このホストの Activity が（作り直しではなく）終了したら、結果は届かないので要求を失敗させる。
     */
    var launchedBy: Any? by mutableStateOf(null)
        internal set

    /**
     * 結果を受け取る役になる。すでに別のホストに決まっていたら何もしない。メインスレッドから呼ぶこと。
     */
    fun claim(hostId: Any) {
        if (launchedBy == null) {
            launchedBy = hostId
        }
    }

    fun fail(e: Throwable) {
        result.completeExceptionally(e)
    }

    /**
     * すべてのホストの中で呼ぶ（前面でなくても、起動したホストなら受け取り口を残しておく必要があるため）。
     * @param isFront host が前面のホストか
     */
    @Composable
    fun Launcher(host: UtComposeTaskManager.HostEntry, isFront: Boolean) {
        val owner = launchedBy
        if (owner == null) {
            if (isFront && target(host.activity)) {
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(this, host) {
                    // 前面のホストでも、次の画面を開いている途中（PAUSED）なら起動しない。
                    // 次の画面の onCreate で出された要求を、呼び出し元の画面が処理してしまわないように。
                    lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
                    claim(host.id)
                }
            }
        } else if (owner == host.id) {
            val registry = (LocalActivityResultRegistryOwner.current ?: host.activity).activityResultRegistry
            DisposableEffect(this, host, registry) {
                // キーが同じなので、Activity の作り直しの間に届いた結果も、登録したときに受け取れる
                val launcher = registry.register(registryKey, contract) { result.complete(it) }
                if (!launched) {
                    launched = true
                    launcher.launch(input)
                }
                onDispose { launcher.unregister() }
            }
        }
    }
}
