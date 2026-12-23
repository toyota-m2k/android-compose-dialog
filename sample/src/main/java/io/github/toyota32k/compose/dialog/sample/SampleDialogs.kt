package io.github.toyota32k.compose.dialog.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.toyota32k.compose.dialog.UtComposeTaskViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.toyota32k.compose.dialog.UtComposeDialog
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 画面に出すログ（プロセス全体で 1 つ。タスクは Activity より長生きするので、結果はここに書く）。
 */
object SampleLog {
    val lines = mutableStateListOf<String>()
    private val format = SimpleDateFormat("HH:mm:ss", Locale.US)
    fun add(s: String) {
        lines.add(0, "${format.format(Date())}  $s")
    }
}

class InputViewModel : UtComposeTaskViewModel() {
    val text = MutableStateFlow("")

    // ViewModel からサブタスクでメッセージボックスを開く例
    fun showHelp(hideParent: Boolean) {
        launchSubTask {
            val dlg = showDialog(MessageDialog("ViewModel から launchSubTask で開いたダイアログ（タスク名：$name）").apply {
                if (!hideParent) parentVisibilityOption = UtComposeDialog.ParentVisibilityOption.NONE
            })
            SampleLog.add("Help: ${dlg.status}")
        }
    }
}

/**
 * 入力欄が 2 つあるダイアログ。
 * - 上：タスクの ViewModel に持つ（作り直しの影響を受けない）
 * - 下：rememberSaveable に持つ（ホストの SaveableStateHolder で保存・復元される）
 */
class InputDialog(mode: DisplayMode) : UtComposeDialog() {
    init {
        title = "Input (${mode.name})"
        displayMode = mode
        draggable = true
        widthOption = WidthOption.LIMIT(480)
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() {
        val vm = viewModel<InputViewModel>()
        val text by vm.text.collectAsState()
        var local by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(text, { vm.text.value = it }, label = { Text("ViewModel") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(local, { local = it }, label = { Text("rememberSaveable") }, modifier = Modifier.fillMaxWidth())
            Row {
                TextButton(onClick = { vm.showHelp(hideParent = true) }) { Text("ヘルプ") }
                TextButton(onClick = { vm.showHelp(hideParent = false) }) { Text("ヘルプ（親を隠さない）") }
            }
        }
    }

    // OK のときの確認：ViewModel 欄が空なら、サブタスクでメッセージを出して閉じない
    override suspend fun confirmToCompletePositive(): Boolean {
        val vm = owner.createViewModel<InputViewModel>()
        if (vm.text.value.isNotBlank()) return true
        owner.awaitSubTask { showDialog(MessageDialog("ViewModel 欄が空です（confirmToCompletePositive から awaitSubTask）")) }
        return false
    }
}

class MessageDialog(message: String) : UtComposeDialog() {
    private val message = message

    init {
        title = "Message"
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() {
        Text(message)
    }
}

/**
 * はい／いいえで答える確認ダイアログ。
 */
class ConfirmDialog(private val message: String) : UtComposeDialog() {
    init {
        title = "Confirm"
        leftButtonType = ButtonType.NO
        rightButtonType = ButtonType.YES
    }

    @Composable
    override fun Content() {
        Text(message)
    }
}

class FrameViewModel : UtComposeTaskViewModel() {
    val text = MutableStateFlow("")
}

/**
 * 外枠の例：オプションボタン（枠付き）、長いタイトル（自動で縮む）、キャンセル時の確認。
 */
class FrameDemoDialog : UtComposeDialog() {
    init {
        title = "とても長いタイトルは、ヘッダに収まるように文字が小さくなります"
        optionButtonType = ButtonType.custom("リセット", positive = false)
        optionButtonWithAccent = true
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.DONE
        draggable = true
        widthOption = WidthOption.LIMIT(480)
    }

    @Composable
    override fun Content() {
        val vm = viewModel<FrameViewModel>()
        val text by vm.text.collectAsState()
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(text, { vm.text.value = it }, label = { Text("何か入力するとキャンセル時に確認") }, modifier = Modifier.fillMaxWidth())
            Text("右ボタンは、入力が空の間は押せません。", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        }
        // 表示中にボタンの有効・無効を変える例（コンポーズ中に State を書き換えないよう SideEffect で）
        androidx.compose.runtime.SideEffect { rightButtonEnabled = text.isNotBlank() }
    }

    // オプションボタン：閉じずに入力をリセットする
    override fun onOptionButtonTapped() {
        owner.createViewModel<FrameViewModel>().text.value = ""
    }

    // キャンセル時の確認。子ダイアログで「はい」なら親は隠したまま閉じ、「いいえ」なら親を再表示する
    override suspend fun confirmToCompleteNegative(): Boolean {
        val vm = owner.createViewModel<FrameViewModel>()
        if (vm.text.value.isBlank()) return true
        return owner.awaitSubTask {
            showDialog(ConfirmDialog("入力を破棄して閉じますか？").apply {
                parentVisibilityOption = ParentVisibilityOption.HIDE_AND_SHOW_ON_NEGATIVE
            }).status.yes
        }
    }
}

/**
 * フッタなし、ヘッダの閉じるボタン（×）だけで閉じるダイアログ。背景のタップでは閉じない。
 */
class CompactCloseDialog : UtComposeDialog() {
    init {
        title = "閉じるボタン"
        noFooter = true
        useCompactCloseButton = true
        cancellable = false
    }

    @Composable
    override fun Content() {
        Text("フッタがなく、右上の × で閉じます。背景をタップしても閉じません。")
    }
}
