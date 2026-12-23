package io.github.toyota32k.compose.dialog

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/**
 * Compose 版ダイアログの基底クラス。
 *
 * 外枠（ヘッダ・フッタ・ボタン・ドラッグ）は共通の UtDialogFrame が描き、サブクラスは [Content] に中身だけを書く。
 * ダイアログのオブジェクトはタスク側にあり、Activity が作り直されても同じものが使われるので、
 * 設定値は普通のプロパティでよい（bundle に保存しない）。表示中に変えたいものは State にしてある。
 *
 * 外枠の構成は android-dialog の dialog_frame と同じ：
 * ```
 * ┌──────────────────────────────────┐
 * │ タイトル                       × │ ← ヘッダ（× は useCompactCloseButton のとき）
 * ├──────────────────────────────────┤
 * │ Content()                        │
 * ├──────────────────────────────────┤
 * │ [オプション]      [左ボタン][右ボタン] │ ← フッタ
 * └──────────────────────────────────┘
 * ```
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

    /**
     * 子ダイアログを開いたときに、このダイアログの親（すぐ下に表示されているダイアログ）をどうするか。
     */
    enum class ParentVisibilityOption {
        /** 何もしない（親も表示したまま） */
        NONE,
        /** 開くときに親を隠し、閉じるときに再表示する（既定） */
        HIDE_AND_SHOW,
        /** 開くときに親を隠し、NEGATIVE（キャンセルなど）で閉じたときだけ再表示する */
        HIDE_AND_SHOW_ON_NEGATIVE,
        /** 開くときに親を隠し、POSITIVE で閉じたときだけ再表示する */
        HIDE_AND_SHOW_ON_POSITIVE,
        /** 開くときに親を隠し、再表示しない */
        HIDE_AND_LEAVE_IT,
    }

    /**
     * フッタのボタンの種類。文字列はリソース（[labelId]）か、そのままの文字列（[label]）で指定する。
     * positive が true なら押したときに [onPositive]、false なら [onNegative] が呼ばれる。
     */
    data class ButtonType(val label: String?, @param:StringRes val labelId: Int, val positive: Boolean) {
        @Composable
        internal fun text(): String = label ?: stringResource(labelId)

        companion object {
            val OK = ButtonType(null, R.string.ucd_ok, true)
            val DONE = ButtonType(null, R.string.ucd_done, true)
            val CLOSE = ButtonType(null, R.string.ucd_close, true)
            val YES = ButtonType(null, R.string.ucd_yes, true)
            val POSITIVE_BACK = ButtonType(null, R.string.ucd_back, true)
            val CANCEL = ButtonType(null, R.string.ucd_cancel, false)
            val NO = ButtonType(null, R.string.ucd_no, false)
            val BACK = ButtonType(null, R.string.ucd_back, false)
            val NEGATIVE_CLOSE = ButtonType(null, R.string.ucd_close, false)

            fun custom(label: String, positive: Boolean) = ButtonType(label, 0, positive)
            fun custom(@StringRes labelId: Int, positive: Boolean) = ButtonType(null, labelId, positive)
        }
    }

    // region 外枠の設定

    /** タイトル（★表示中に変えてよい） */
    var title: String by mutableStateOf("")

    /** フッタの左のボタン。null ならなし（★） */
    var leftButtonType: ButtonType? by mutableStateOf(null)

    /** フッタの右のボタン。null ならなし（★） */
    var rightButtonType: ButtonType? by mutableStateOf(null)

    /** フッタの左端のオプションボタン。null ならなし（★）。押されたら [onOptionButtonTapped] */
    var optionButtonType: ButtonType? by mutableStateOf(null)

    /** オプションボタンを枠付き（強調）で表示するか */
    var optionButtonWithAccent: Boolean = false

    /** ボタンの有効・無効（★） */
    var leftButtonEnabled: Boolean by mutableStateOf(true)
    var rightButtonEnabled: Boolean by mutableStateOf(true)
    var optionButtonEnabled: Boolean by mutableStateOf(true)

    /** ヘッダ（タイトル）を表示しない */
    var noHeader: Boolean = false

    /** フッタ（ボタン）を表示しない */
    var noFooter: Boolean = false

    /** ヘッダの右端に、Windows 風の閉じるボタン（×）を表示する。通常は noFooter = true と一緒に使う。押されたら [onNegative] */
    var useCompactCloseButton: Boolean = false

    /**
     * 左右のボタンがないとき、その場所を空けておくか（true、既定）、詰めるか（false）。
     * android-dialog の invisibleBuiltInButton と同じ。
     */
    var invisibleBuiltInButton: Boolean = true

    // endregion

    // region 振る舞いの設定

    /** 背景のタップや戻るボタンで閉じられるか（★） */
    var cancellable: Boolean by mutableStateOf(true)

    /** 背景のタップや戻るボタンで閉じるとき、POSITIVE 扱いにするか（既定は NEGATIVE） */
    var positiveCancellable: Boolean = false

    var displayMode: DisplayMode = DisplayMode.OVERLAY
    var draggable: Boolean = true

    /** このダイアログを子として開いたときに、親をどうするか */
    var parentVisibilityOption: ParentVisibilityOption = ParentVisibilityOption.HIDE_AND_SHOW

    // endregion

    var status: Status by mutableStateOf(Status.UNKNOWN)
        private set

    /**
     * 子ダイアログによって隠されているか。ホストはこれが true の間、このダイアログを描かない（背景も含めて透明にする）。
     */
    internal var hiddenByChild: Boolean by mutableStateOf(false)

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
     * このダイアログを表示しているタスク。表示する前は例外。
     * [confirmToCompletePositive] の中から、`owner.awaitSubTask { showDialog(...) }` のように使う。
     */
    val owner: UtComposeTask get() = task ?: error("the dialog is not shown yet.")

    /**
     * 結果を決めてダイアログを閉じる。確認（confirmToComplete～）は行わない。
     */
    fun complete(status: Status) {
        if (this.status.finished) return
        this.status = status
        completion.complete(Unit)
    }

    /**
     * POSITIVE のボタンが押されたとき。[confirmToCompletePositive] が true を返したら閉じる。
     */
    open fun onPositive() {
        confirmAndComplete(Status.POSITIVE) { confirmToCompletePositive() }
    }

    /**
     * NEGATIVE のボタン、閉じるボタン（×）、背景のタップ、戻るボタンで呼ばれる。
     * [confirmToCompleteNegative] が true を返したら閉じる。
     */
    open fun onNegative() {
        confirmAndComplete(Status.NEGATIVE) { confirmToCompleteNegative() }
    }

    /**
     * オプションボタンが押されたとき。既定では NEUTRAL で閉じる。
     * 閉じずに何かをする場合（設定のリセットなど）はオーバーライドする。
     */
    open fun onOptionButtonTapped() {
        complete(Status.NEUTRAL)
    }

    /**
     * POSITIVE で閉じてよいかを確かめる。false を返すと閉じない。
     * suspend なので、確認のためにメッセージボックスなどを出してもよい。
     */
    open suspend fun confirmToCompletePositive(): Boolean = true

    /**
     * NEGATIVE で閉じてよいかを確かめる。false を返すと閉じない（通信中は閉じさせない、など）。
     */
    open suspend fun confirmToCompleteNegative(): Boolean = true

    /**
     * 確認はタスクの子のコルーチンで動くので、タスクがキャンセルされると一緒に終わる。
     * 確認中にボタンがもう一度押されても無視する。
     */
    private var confirming = false
    private fun confirmAndComplete(status: Status, confirm: suspend () -> Boolean) {
        val task = this.task ?: return
        if (confirming || this.status.finished) return
        confirming = true
        UtComposeTaskManager.scope.launch(task.job) {
            try {
                if (confirm()) {
                    complete(status)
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

    /**
     * フッタのボタンが押された。
     */
    internal fun onButtonTapped(type: ButtonType) {
        if (type.positive) onPositive() else onNegative()
    }

    /**
     * 背景がタップされた、または戻るボタンが押された。
     */
    internal fun onCancelRequested() {
        if (!cancellable) return
        if (positiveCancellable) onPositive() else onNegative()
    }

    // endregion

    /**
     * ダイアログの中身。
     * この中の `viewModel<T>()` は、ダイアログを表示したタスクの ViewModel を返す。
     */
    @Composable
    abstract fun Content()
}
