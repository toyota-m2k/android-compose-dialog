package io.github.toyota32k.compose.dialog

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max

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

    var displayMode: DisplayMode = UtComposeDialogConfig.displayMode

    /** ヘッダのドラッグで動かせるか */
    var draggable: Boolean = UtComposeDialogConfig.draggable

    /** ドラッグ中、上下の位置を画面内に収めるか。false なら、下は 50dp だけ残してはみ出せる（上は画面の上端まで） */
    var clipVerticalOnDrag: Boolean = true

    /** ドラッグ中、左右の位置を画面内に収めるか。false なら、幅の半分まではみ出せる */
    var clipHorizontalOnDrag: Boolean = true

    /** 表示・非表示のときにフェードするか */
    var animationEffect: Boolean = UtComposeDialogConfig.animationEffect

    /** このダイアログを子として開いたときに、親をどうするか */
    var parentVisibilityOption: ParentVisibilityOption = ParentVisibilityOption.HIDE_AND_SHOW

    /** キーボードが出たときの扱い */
    var keyboardAdjust: UtKeyboardAdjust = UtComposeDialogConfig.keyboardAdjust

    /**
     * ダイアログを置く領域から除く画面の部分（システムバー、切り欠き、キーボード）。
     * 既定は WindowInsets.safeDrawing。キーボードは [keyboardAdjust] で扱うので、ここに ime を含めても含めなくてもよい。
     */
    var windowInsets: @Composable () -> WindowInsets = { WindowInsets.safeDrawing }

    // endregion

    // region 大きさと位置

    /**
     * 幅の決め方（android-dialog と同じ。数値は dp）。
     * - COMPACT: 中身に合わせる（最小は UtComposeDialogConfig.compactMinWidth）
     * - FULL: 画面いっぱい（余白を除く）
     * - FIXED(n): n dp に固定
     * - LIMIT(n): 画面いっぱいまで広げるが、n dp を超えない
     */
    sealed class WidthOption {
        data object COMPACT : WidthOption()
        data object FULL : WidthOption()
        data class FIXED(val width: Int) : WidthOption()
        data class LIMIT(val width: Int) : WidthOption()
    }

    /**
     * 高さの決め方（android-dialog と同じ。数値は dp。CUSTOM はない）。
     * - COMPACT: 中身に合わせる
     * - FULL: 画面いっぱい（余白を除く）
     * - FIXED(n): n dp に固定
     * - LIMIT(n): 画面いっぱいまで広げるが、n dp を超えない
     * - AUTO_SCROLL: 中身に合わせ、画面に収まらなければスクロールする（[scrollable] を true にしたのと同じ）
     */
    sealed class HeightOption {
        data object COMPACT : HeightOption()
        data object FULL : HeightOption()
        data object AUTO_SCROLL : HeightOption()
        data class FIXED(val height: Int) : HeightOption()
        data class LIMIT(val height: Int) : HeightOption()
    }

    /**
     * 表示位置（android-dialog と同じ）。
     * CUSTOM は [customPosition]（領域の左上からの位置）に置く。
     */
    enum class GravityOption { CENTER, RIGHT_TOP, LEFT_TOP, CUSTOM }

    var widthOption: WidthOption = WidthOption.COMPACT
    var heightOption: HeightOption = HeightOption.COMPACT
    var gravityOption: GravityOption = GravityOption.CENTER

    /** gravityOption = CUSTOM のときの位置（ダイアログの左上。領域の左上から） */
    var customPosition: DpOffset = DpOffset.Zero

    /**
     * 外枠が中身を縦スクロールで包むか。中身が LazyColumn など自分でスクロールするものなら false のままにする。
     * heightOption = AUTO_SCROLL のときは常に包む。
     */
    var scrollable: Boolean = false

    /** 中身のまわりの余白。null なら UtComposeDialogConfig.bodyPadding（その既定はスマホ 8dp、タブレット 12dp） */
    var bodyPadding: PaddingValues? = null

    /** 画面の端との余白（UtComposeDialogConfig.dialogMarginOnPortrait / OnLandscape）を付けない */
    var noDialogMargin: Boolean = false

    // endregion

    // region 背景・中身を覆う表示・進捗

    /** 背景の色。null なら UtComposeDialogConfig の既定（cancellable かどうかで変わる） */
    var guardColor: UtGuardColor? = null

    /** 中身を覆う表示の色。null なら UtComposeDialogConfig.defaultBodyGuardColor */
    var bodyGuardColor: UtGuardColor? = null

    /**
     * 中身を覆って操作できなくする（★）。通信中などに使う。ヘッダとフッタは覆わない。
     * 覆いの上には [BodyGuardContent] が描かれる（既定は、[centerProgressVisible] のとき中央の進捗リング）。
     */
    var bodyGuardVisible: Boolean by mutableStateOf(false)

    /** 中身を覆う表示の中央に進捗リングを出す（★）。[bodyGuardVisible] が true のときだけ見える */
    var centerProgressVisible: Boolean by mutableStateOf(false)

    /** タイトルの右に小さな進捗リングを出す（★） */
    var progressOnTitleBar: Boolean by mutableStateOf(false)

    // endregion

    var status: Status by mutableStateOf(Status.UNKNOWN)
        private set

    /**
     * 子ダイアログによって隠されているか。ホストはこれが true の間、このダイアログを描かない（背景も含めて透明にする）。
     */
    internal var hiddenByChild: Boolean by mutableStateOf(false)

    // region ドラッグ

    /** 本来の位置（gravityOption で決まる位置）からのずれ（px）。ダイアログのオブジェクトに持つので、回転しても保たれる。 */
    internal var offset: Offset by mutableStateOf(Offset.Zero)

    /** ずらせる範囲（px）。配置のたびに更新する（State にしない）。 */
    internal var offsetMin: Offset = Offset.Zero
    internal var offsetMax: Offset = Offset.Zero

    internal fun clampOffset(o: Offset): Offset =
        Offset(
            o.x.coerceIn(offsetMin.x, max(offsetMin.x, offsetMax.x)),
            o.y.coerceIn(offsetMin.y, max(offsetMin.y, offsetMax.y)),
        )

    internal fun dragBy(delta: Offset) {
        offset = clampOffset(offset + delta)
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

    // region 表示・非表示のアニメーション

    /** フェードインを済ませたか（回転で作り直したときに、もう一度フェードインしないように） */
    internal var fadedIn = false

    /** ホストに描かれたか。描かれていなければフェードアウトを待たない */
    internal var drawn = false

    private val fadedOut = CompletableDeferred<Unit>()
    internal fun notifyFadedOut() {
        fadedOut.complete(Unit)
    }

    /** 閉じたあと、フェードアウトが終わるのを待つ（描かれていないとき、アニメーションしないときは待たない） */
    internal suspend fun awaitFadeOut() {
        if (!animationEffect || !drawn) return
        withTimeoutOrNull(UtComposeDialogConfig.fadeOutDuration + 300L) { fadedOut.await() }
    }

    // endregion

    /**
     * キーが押された。true を返すと、そのキーは処理済みになる。
     * ダイアログの中のどこかにフォーカスがあるときに呼ばれる（中身の入力欄などが先に処理する）。
     */
    open fun onKeyEvent(event: KeyEvent): Boolean = false

    /**
     * ダイアログの中身。
     * この中の `viewModel<T>()` は、ダイアログを表示したタスクの ViewModel を返す。
     */
    @Composable
    abstract fun Content()

    /**
     * ヘッダ。差し替えるときはオーバーライドする。
     * 既定のヘッダに何かを足すときは、`UtDialogFrameDefaults.Header(this)` を中で呼ぶ。
     */
    @Composable
    open fun Header() {
        UtDialogFrameDefaults.Header(this)
    }

    /**
     * フッタ。差し替えるときはオーバーライドする。
     * 既定のフッタに何かを足すときは、`UtDialogFrameDefaults.Footer(this)` を中で呼ぶ。
     */
    @Composable
    open fun Footer() {
        UtDialogFrameDefaults.Footer(this)
    }

    /**
     * 中身を覆う表示（[bodyGuardVisible]）の上に描くもの。既定は、[centerProgressVisible] のとき中央の進捗リング。
     * 進捗の詳しい表示（何件中何件など）を出すときはオーバーライドする。
     */
    @Composable
    open fun BoxScope.BodyGuardContent() {
        if (centerProgressVisible) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}
