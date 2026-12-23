package io.github.toyota32k.compose.dialog

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * メッセージボックス。タイトル、メッセージ、ボタン（1～3 個）だけの簡単なダイアログ。
 * android-dialog の UtMessageBox（AlertDialog）に当たるが、外枠は UtComposeDialog と共通。
 *
 * ボタンの対応：
 * - 右ボタン … POSITIVE（OK / はい など）
 * - 左ボタン … NEGATIVE（キャンセル / いいえ など）
 * - オプションボタン（左端）… NEUTRAL（3 択のときだけ）
 *
 * 通常は直接使わず、`showConfirmMessageBox()` などの拡張関数を使う。
 */
open class UtComposeMessageBox(title: String?, val message: String?) : UtComposeDialog() {
    init {
        if (title != null) {
            this.title = title
        } else {
            noHeader = true
        }
        // ボタンがないところを空けておく必要はない
        invisibleBuiltInButton = false
    }

    @Composable
    override fun Content() {
        val message = message ?: return
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }

    companion object {
        /** OK ボタンだけ */
        fun createForConfirm(title: String?, message: String?, okLabel: String? = null, cancellable: Boolean = true) =
            UtComposeMessageBox(title, message).apply {
                rightButtonType = okLabel?.let { ButtonType.custom(it, true) } ?: ButtonType.OK
                this.cancellable = cancellable
                // 確認だけなので、背景のタップや戻るボタンで閉じても POSITIVE（OK）と同じ扱い
                positiveCancellable = true
            }

        /** OK / キャンセル */
        fun createForOkCancel(title: String?, message: String?, okLabel: String? = null, cancelLabel: String? = null, cancellable: Boolean = true) =
            UtComposeMessageBox(title, message).apply {
                rightButtonType = okLabel?.let { ButtonType.custom(it, true) } ?: ButtonType.OK
                leftButtonType = cancelLabel?.let { ButtonType.custom(it, false) } ?: ButtonType.CANCEL
                this.cancellable = cancellable
            }

        /** はい / いいえ */
        fun createForYesNo(title: String?, message: String?, yesLabel: String? = null, noLabel: String? = null, cancellable: Boolean = false) =
            UtComposeMessageBox(title, message).apply {
                rightButtonType = yesLabel?.let { ButtonType.custom(it, true) } ?: ButtonType.YES
                leftButtonType = noLabel?.let { ButtonType.custom(it, false) } ?: ButtonType.NO
                this.cancellable = cancellable
            }

        /** POSITIVE / NEUTRAL / NEGATIVE の 3 択 */
        fun createForThreeChoices(title: String?, message: String?, positiveLabel: String, neutralLabel: String, negativeLabel: String, cancellable: Boolean = false) =
            UtComposeMessageBox(title, message).apply {
                rightButtonType = ButtonType.custom(positiveLabel, true)
                leftButtonType = ButtonType.custom(negativeLabel, false)
                // オプションボタンの既定の動作は NEUTRAL で閉じる
                optionButtonType = ButtonType.custom(neutralLabel, false)
                this.cancellable = cancellable
            }
    }
}
