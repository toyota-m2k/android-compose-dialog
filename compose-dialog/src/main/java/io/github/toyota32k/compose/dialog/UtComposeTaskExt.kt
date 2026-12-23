package io.github.toyota32k.compose.dialog

import androidx.annotation.StringRes

/*
 * メッセージボックス・選択ボックスを表示する UtComposeTask の拡張関数。
 * 名前と引数は android-dialog（IUtImmortalTask の拡張関数）と同じにしてある。
 * レシーバが違うので、移行中に両方を import しても衝突しない。
 *
 * いずれも、ユーザーが閉じるまでサスペンドする。
 * @StringRes を取るオーバーロードでは、0 は null（なし）として扱う。
 */

private fun str(@StringRes id: Int): String? {
    if (id == 0) return null
    val context = UtComposeTaskManager.application ?: error("no application. UtComposeDialogHost has not been shown yet.")
    return context.getString(id)
}

// region メッセージボックス

/** OK ボタンだけのメッセージボックス */
suspend fun UtComposeTask.showConfirmMessageBox(title: String?, message: String?, okLabel: String? = null, cancellable: Boolean = true) {
    showDialog(UtComposeMessageBox.createForConfirm(title, message, okLabel, cancellable))
}

suspend fun UtComposeTask.showConfirmMessageBox(@StringRes title: Int, @StringRes message: Int, cancellable: Boolean = true) =
    showConfirmMessageBox(str(title), str(message), cancellable = cancellable)

/** OK / キャンセル。OK なら true */
suspend fun UtComposeTask.showOkCancelMessageBox(title: String?, message: String?, okLabel: String? = null, cancelLabel: String? = null, cancellable: Boolean = true): Boolean =
    showDialog(UtComposeMessageBox.createForOkCancel(title, message, okLabel, cancelLabel, cancellable)).status.ok

suspend fun UtComposeTask.showOkCancelMessageBox(@StringRes title: Int, @StringRes message: Int, cancellable: Boolean = true): Boolean =
    showOkCancelMessageBox(str(title), str(message), cancellable = cancellable)

/** はい / いいえ。はいなら true */
suspend fun UtComposeTask.showYesNoMessageBox(title: String?, message: String?, yesLabel: String? = null, noLabel: String? = null, cancellable: Boolean = false): Boolean =
    showDialog(UtComposeMessageBox.createForYesNo(title, message, yesLabel, noLabel, cancellable)).status.yes

suspend fun UtComposeTask.showYesNoMessageBox(@StringRes title: Int, @StringRes message: Int, cancellable: Boolean = false): Boolean =
    showYesNoMessageBox(str(title), str(message), cancellable = cancellable)

/** 3 択。POSITIVE / NEUTRAL / NEGATIVE のどれかを返す */
suspend fun UtComposeTask.showThreeChoicesMessageBox(title: String?, message: String?, positiveLabel: String, neutralLabel: String, negativeLabel: String, cancellable: Boolean = false): UtComposeDialog.Status =
    showDialog(UtComposeMessageBox.createForThreeChoices(title, message, positiveLabel, neutralLabel, negativeLabel, cancellable)).status

suspend fun UtComposeTask.showThreeChoicesMessageBox(@StringRes title: Int, @StringRes message: Int, @StringRes positiveLabel: Int, @StringRes neutralLabel: Int, @StringRes negativeLabel: Int, cancellable: Boolean = false): UtComposeDialog.Status =
    showThreeChoicesMessageBox(str(title), str(message), str(positiveLabel)!!, str(neutralLabel)!!, str(negativeLabel)!!, cancellable)

// endregion

// region 選択ボックス

/** 一覧から 1 つ選ぶ（タップで決まる）。選ばれた位置、選ばれなかったら -1 */
suspend fun UtComposeTask.showSingleSelectionBox(title: String?, items: List<String>, cancellable: Boolean = false): Int {
    val box = showDialog(UtComposeSingleSelectionBox(title, items).apply { this.cancellable = cancellable })
    return if (box.status.positive) box.selectedIndex else -1
}

suspend fun UtComposeTask.showSingleSelectionBox(title: String?, items: Array<String>, cancellable: Boolean = false): Int =
    showSingleSelectionBox(title, items.asList(), cancellable)

/**
 * ラジオボタンで 1 つ選ぶ（OK で決まる）。選ばれた位置、キャンセルされたら -1。
 * cancelLabel が null ならキャンセルボタンを出さない。
 */
suspend fun UtComposeTask.showRadioSelectionBox(title: String?, items: List<String>, initialSelection: Int, okLabel: String? = null, cancelLabel: String? = "", cancellable: Boolean = true): Int {
    val box = UtComposeRadioSelectionBox(title, items, initialSelection).apply {
        setSelectionButtons(okLabel, cancelLabel)
        this.cancellable = cancellable
    }
    showDialog(box)
    return if (box.status.positive) box.selectedIndex else -1
}

suspend fun UtComposeTask.showRadioSelectionBox(title: String?, items: Array<String>, initialSelection: Int, okLabel: String? = null, cancelLabel: String? = "", cancellable: Boolean = true): Int =
    showRadioSelectionBox(title, items.asList(), initialSelection, okLabel, cancelLabel, cancellable)

/**
 * チェックボックスで複数選ぶ（OK で決まる）。選択状態の配列、キャンセルされたら空の配列。
 * cancelLabel が null ならキャンセルボタンを出さない。
 */
suspend fun UtComposeTask.showMultiSelectionBox(title: String?, items: List<String>, initialSelections: BooleanArray?, okLabel: String? = null, cancelLabel: String? = "", cancellable: Boolean = true): BooleanArray {
    val box = UtComposeMultiSelectionBox(title, items, initialSelections).apply {
        setSelectionButtons(okLabel, cancelLabel)
        this.cancellable = cancellable
    }
    showDialog(box)
    return if (box.status.positive) box.selectionFlags else BooleanArray(0)
}

suspend fun UtComposeTask.showMultiSelectionBox(title: String?, items: Array<String>, initialSelections: BooleanArray?, okLabel: String? = null, cancelLabel: String? = "", cancellable: Boolean = true): BooleanArray =
    showMultiSelectionBox(title, items.asList(), initialSelections, okLabel, cancelLabel, cancellable)

/**
 * OK / キャンセルのボタンを設定する。
 * okLabel: null なら標準の「OK」。
 * cancelLabel: "" なら標準の「キャンセル」、null ならキャンセルボタンなし。
 */
private fun UtComposeDialog.setSelectionButtons(okLabel: String?, cancelLabel: String?) {
    rightButtonType = okLabel?.let { UtComposeDialog.ButtonType.custom(it, true) } ?: UtComposeDialog.ButtonType.OK
    leftButtonType = when {
        cancelLabel == null -> null
        cancelLabel.isEmpty() -> UtComposeDialog.ButtonType.CANCEL
        else -> UtComposeDialog.ButtonType.custom(cancelLabel, false)
    }
}

// endregion
