package io.github.toyota32k.compose.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/**
 * Compose 版ダイアログの基底クラス。
 *
 * 外枠（タイトル、ボタン、ドラッグ）は共通の UtDialogFrame が描き、サブクラスは [Content] に中身だけを書く。
 * ダイアログのオブジェクトはタスク側にあり、Activity が作り直されても同じものが使われるので、
 * 設定値は普通のプロパティでよい（bundle に保存しない）。表示中に変えたいものは State にしてある。
 */
abstract class UtComposeDialog {
    enum class Status {
        UNKNOWN, POSITIVE, NEGATIVE, NEUTRAL;

        val finished: Boolean get() = this != UNKNOWN
        val ok: Boolean get() = this == POSITIVE
        val yes: Boolean get() = this == POSITIVE
        val positive: Boolean get() = this == POSITIVE
        val cancel: Boolean get() = this == NEGATIVE
        val no: Boolean get() = this == NEGATIVE
        val negative: Boolean get() = this == NEGATIVE
        val neutral: Boolean get() = this == NEUTRAL
    }

    /**
     * OVERLAY: Activity の画面の上に重ねて描く（android-dialog のフラグメントモードに当たる）。
     * WINDOW: Compose の Dialog（別ウィンドウ）で描く（android-dialog のダイアログモードに当たる）。
     */
    enum class DisplayMode { OVERLAY, WINDOW }

    data class ButtonType(val label: String, val positive: Boolean) {
        companion object {
            val OK = ButtonType("OK", true)
            val DONE = ButtonType("Done", true)
            val CLOSE = ButtonType("Close", true)
            val CANCEL = ButtonType("Cancel", false)
        }
    }

    var title: String by mutableStateOf("")
    var leftButtonType: ButtonType? by mutableStateOf(null)
    var rightButtonType: ButtonType? by mutableStateOf(null)
    var cancellable: Boolean by mutableStateOf(true)
    var displayMode: DisplayMode = DisplayMode.OVERLAY
    var draggable: Boolean = true

    var status: Status by mutableStateOf(Status.UNKNOWN)
        private set

    // region ドラッグ

    /** 中央からのずれ（px）。ダイアログのオブジェクトに持つので、回転しても保たれる。 */
    internal var offset: Offset by mutableStateOf(Offset.Zero)

    /** ずらせる範囲（px）。配置のたびに更新する（State にしない）。 */
    internal var offsetLimit: Offset = Offset.Zero

    internal fun dragBy(delta: Offset) {
        val o = offset + delta
        offset = Offset(o.x.coerceIn(-offsetLimit.x, offsetLimit.x), o.y.coerceIn(-offsetLimit.y, offsetLimit.y))
    }

    // endregion

    // region 結果

    private var task: UtComposeTask? = null
    private val completion = CompletableDeferred<Unit>()

    internal fun attach(task: UtComposeTask) {
        check(this.task == null) { "a dialog instance can be shown only once." }
        this.task = task
    }

    internal suspend fun awaitCompletion() = completion.await()

    /**
     * 結果を決めてダイアログを閉じる。
     */
    fun complete(status: Status) {
        if (this.status.finished) return
        this.status = status
        completion.complete(Unit)
    }

    /**
     * POSITIVE のボタンが押されたとき。[confirmToCompletePositive] が true を返したら閉じる。
     * 確認はタスクの子のコルーチンで動くので、タスクがキャンセルされると一緒に終わる。確認中にもう一度押されても無視する。
     */
    open fun onPositive() {
        val task = this.task ?: return
        if (confirming) return
        confirming = true
        UtComposeTaskManager.scope.launch(task.job) {
            try {
                if (confirmToCompletePositive()) {
                    complete(Status.POSITIVE)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 子の例外はタスク全体を失敗させるので、ここで止める
                UtComposeTaskManager.logger.error(e)
            } finally {
                confirming = false
            }
        }
    }
    private var confirming = false

    /**
     * このダイアログを表示しているタスク。表示する前は例外。
     * [confirmToCompletePositive] の中から、`owner.awaitSubTask { showDialog(...) }` のように使う。
     */
    val owner: UtComposeTask get() = task ?: error("the dialog is not shown yet.")

    /**
     * NEGATIVE のボタン、背景のタップ、戻るボタンで呼ばれる。
     */
    open fun onNegative() {
        complete(Status.NEGATIVE)
    }

    /**
     * POSITIVE で閉じてよいかを確かめる。false を返すと閉じない。
     * suspend なので、確認のためにメッセージボックスなどを出してもよい。
     */
    open suspend fun confirmToCompletePositive(): Boolean = true

    // endregion

    /**
     * ダイアログの中身。
     * この中の `viewModel<T>()` は、ダイアログを表示したタスクの ViewModel を返す。
     */
    @Composable
    abstract fun Content()
}
