package io.github.toyota32k.compose.dialog.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.toyota32k.compose.dialog.UtComposeDialog
import io.github.toyota32k.compose.dialog.UtComposeTask
import io.github.toyota32k.compose.dialog.UtComposeTaskViewModel
import io.github.toyota32k.compose.dialog.UtDialogFrameDefaults
import io.github.toyota32k.compose.dialog.UtGuardColor
import io.github.toyota32k.compose.dialog.UtKeyboardAdjust
import io.github.toyota32k.compose.dialog.showRadioSelectionBox
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class OptionViewModel : UtComposeTaskViewModel() {
    val text = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    val progress = MutableStateFlow(0)

    /** 時間のかかる処理のまね。ViewModel のスコープで動かすので、回転しても続く */
    fun runBusy() {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            for (i in 1..30) {
                progress.value = i
                delay(100)
            }
            busy.value = false
        }
    }
}

/**
 * 表示オプションの確認用ダイアログ。
 */
class OptionDemoDialog(
    width: WidthOption,
    height: HeightOption,
    gravity: GravityOption,
    keyboard: UtKeyboardAdjust,
    private val lines: Int,
) : UtComposeDialog() {
    init {
        title = "表示オプション"
        widthOption = width
        heightOption = height
        gravityOption = gravity
        customPosition = DpOffset(40.dp, 120.dp)
        keyboardAdjust = keyboard
        scrollable = true
        draggable = true
        guardColor = UtGuardColor.DIM
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() {
        val vm = viewModel<OptionViewModel>()
        val text by vm.text.collectAsState()
        // SideEffect の中でだけ読むと、変化しても再コンポーズされない（読み取りが記録されない）ので、ここで値を取り出しておく
        val busy = vm.busy.collectAsState().value
        // 処理中は中身を覆い、中央とタイトルバーに進捗を出す
        SideEffect {
            bodyGuardVisible = busy
            centerProgressVisible = busy
            progressOnTitleBar = busy
            rightButtonEnabled = !busy
        }
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(text, { vm.text.value = it }, label = { Text("入力欄（キーボードの確認）") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.runBusy() }, modifier = Modifier.padding(vertical = 8.dp)) { Text("3 秒の処理（中身を覆う）") }
            for (i in 1..lines) {
                Text("$i 行目", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    // 中身を覆う表示の上に、進捗の数字も出す
    @Composable
    override fun androidx.compose.foundation.layout.BoxScope.BodyGuardContent() {
        val vm = viewModel<OptionViewModel>()
        val progress by vm.progress.collectAsState()
        androidx.compose.material3.CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center))
        Text("$progress / 30", Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(8.dp))
    }

    // 既定のフッタの上に、説明の行を足す
    @Composable
    override fun Footer() {
        Column {
            Text(
                "F1 キーでログに書く（onKeyEvent）",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            UtDialogFrameDefaults.Footer(this@OptionDemoDialog)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp && event.key == Key.F1) {
            SampleLog.add("onKeyEvent: F1")
            return true
        }
        return false
    }
}

/**
 * ラジオ選択でオプションを選んでから、表示オプションのダイアログを出す。
 */
fun showOptionDemo() {
    UtComposeTask.launch("options") {
        val widths = listOf(UtComposeDialog.WidthOption.COMPACT, UtComposeDialog.WidthOption.FULL, UtComposeDialog.WidthOption.FIXED(300), UtComposeDialog.WidthOption.LIMIT(400))
        val heights = listOf(UtComposeDialog.HeightOption.COMPACT, UtComposeDialog.HeightOption.FULL, UtComposeDialog.HeightOption.FIXED(300), UtComposeDialog.HeightOption.LIMIT(400), UtComposeDialog.HeightOption.AUTO_SCROLL)
        val gravities = UtComposeDialog.GravityOption.entries
        val keyboards = UtKeyboardAdjust.entries
        val w = showRadioSelectionBox("幅", widths.map { it.toString() }, OptionMemory.width).takeIf { it >= 0 } ?: return@launch
        val h = showRadioSelectionBox("高さ", heights.map { it.toString() }, OptionMemory.height).takeIf { it >= 0 } ?: return@launch
        val g = showRadioSelectionBox("位置", gravities.map { it.name }, OptionMemory.gravity).takeIf { it >= 0 } ?: return@launch
        val k = showRadioSelectionBox("キーボード", keyboards.map { it.name }, OptionMemory.keyboard).takeIf { it >= 0 } ?: return@launch
        val n = showRadioSelectionBox("中身の行数", listOf("3", "40"), OptionMemory.lines).takeIf { it >= 0 } ?: return@launch
        OptionMemory.width = w; OptionMemory.height = h; OptionMemory.gravity = g; OptionMemory.keyboard = k; OptionMemory.lines = n
        val dlg = showDialog(OptionDemoDialog(widths[w], heights[h], gravities[g], keyboards[k], if (n == 0) 3 else 40))
        SampleLog.add("Options: ${dlg.status}")
    }
}

private object OptionMemory {
    var width = 0
    var height = 0
    var gravity = 0
    var keyboard = 1
    var lines = 0
}
