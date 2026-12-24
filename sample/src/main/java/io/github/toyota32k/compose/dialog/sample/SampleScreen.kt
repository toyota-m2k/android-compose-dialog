package io.github.toyota32k.compose.dialog.sample

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.toyota32k.compose.dialog.UtComposeDialog.DisplayMode
import io.github.toyota32k.compose.dialog.UtComposeTask
import io.github.toyota32k.compose.dialog.showConfirmMessageBox
import io.github.toyota32k.compose.dialog.showMultiSelectionBox
import io.github.toyota32k.compose.dialog.showOkCancelMessageBox
import io.github.toyota32k.compose.dialog.showRadioSelectionBox
import io.github.toyota32k.compose.dialog.showSingleSelectionBox
import io.github.toyota32k.compose.dialog.showThreeChoicesMessageBox
import io.github.toyota32k.compose.dialog.showYesNoMessageBox
import kotlin.concurrent.thread

@Composable
fun SampleScreen(activityName: String, isSub: Boolean, onClose: () -> Unit = {}) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(activityName, style = MaterialTheme.typography.headlineSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ showInput(DisplayMode.OVERLAY) }) { Text("Input (OVERLAY)") }
            Button({ showInput(DisplayMode.WINDOW) }) { Text("Input (WINDOW)") }
            Button({ showFrameDemo() }) { Text("外枠の例") }
            Button({ showCompactClose() }) { Text("閉じるボタン") }
            Button({ showFromBackground() }) { Text("3 秒後に別スレッドから表示") }
            Button({ activityResultDemo() }) { Text("ActivityResult") }
            Button({ messageBoxes() }) { Text("メッセージボックス") }
            Button({ singleSelection() }) { Text("単一選択") }
            Button({ radioSelection() }) { Text("ラジオ選択") }
            Button({ multiSelection() }) { Text("複数選択") }
            Button({ showOptionDemo() }) { Text("表示オプション") }
            Button({ showCompactDemo() }) { Text("COMPACT の幅") }
            if (isSub) {
                Button({
                    SubActivity.setResult(context as Activity, "from Sub")
                    onClose()
                }) { Text("結果を返して閉じる") }
                Button(onClose) { Text("閉じる") }
            } else {
                Button({ context.startActivity(Intent(context, SubActivity::class.java)) }) { Text("SubActivity を開く") }
            }
        }
        HorizontalDivider()
        LazyColumn {
            items(SampleLog.lines) { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun showInput(mode: DisplayMode) {
    UtComposeTask.launch("input-$mode") {
        createViewModel<InputViewModel>().text.value = "initial"
        val dlg = showDialog(InputDialog(mode))
        SampleLog.add("Input($mode): ${dlg.status} vm='${viewModelText()}'")
    }
}

private fun UtComposeTask.viewModelText(): String = createViewModel<InputViewModel>().text.value

private fun showFromBackground() {
    SampleLog.add("waiting 3 sec on a background thread...")
    thread {
        Thread.sleep(3000)
        UtComposeTask.launch("background") {
            val dlg = showDialog(MessageDialog("別スレッドから launch したタスクのダイアログ"))
            SampleLog.add("Background: ${dlg.status}")
        }
    }
}



private fun showFrameDemo() {
    UtComposeTask.launch("frame") {
        val dlg = showDialog(FrameDemoDialog())
        SampleLog.add("Frame: ${dlg.status} text='${createViewModel<FrameViewModel>().text.value}'")
    }
}

private fun showCompactClose() {
    UtComposeTask.launch("compact") {
        val dlg = showDialog(CompactCloseDialog())
        SampleLog.add("CompactClose: ${dlg.status}")
    }
}

/**
 * メッセージボックスを順に表示する。
 */
private fun messageBoxes() {
    UtComposeTask.launch("messageBoxes") {
        showConfirmMessageBox("確認", "OK ボタンだけのメッセージボックスです。背景のタップでも閉じます。")
        val ok = showOkCancelMessageBox("OK / キャンセル", "続けますか？")
        SampleLog.add("OkCancel: $ok")
        if (!ok) return@launch
        val yes = showYesNoMessageBox(null, "タイトルなしの「はい／いいえ」です。背景のタップでは閉じません。")
        SampleLog.add("YesNo: $yes")
        val status = showThreeChoicesMessageBox("エラー", "ファイルの書き込みに失敗しました。", "再試行", "スキップ", "中止")
        SampleLog.add("ThreeChoices: $status")
        showConfirmMessageBox("長い文章", (1..40).joinToString("\n") { "$it 行目：長いメッセージはスクロールします。" })
    }
}

private val sampleItems = (1..30).map { "項目 $it" }
private var radioSelected = 0
private var multiSelected = BooleanArray(0)

private fun singleSelection() {
    UtComposeTask.launch("single") {
        val index = showSingleSelectionBox("1 つ選ぶ（30 項目）", sampleItems, cancellable = true)
        SampleLog.add("SingleSelection: $index")
    }
}

private fun radioSelection() {
    UtComposeTask.launch("radio") {
        val index = showRadioSelectionBox("ラジオ選択", listOf("小", "中", "大"), radioSelected)
        SampleLog.add("RadioSelection: $index")
        if (index >= 0) radioSelected = index
    }
}

private fun multiSelection() {
    UtComposeTask.launch("multi") {
        val flags = showMultiSelectionBox("複数選択（キャンセルなし）", listOf("りんご", "みかん", "ぶどう", "もも"), multiSelected, cancelLabel = null)
        SampleLog.add("MultiSelection: ${flags.joinToString()}")
        if (flags.isNotEmpty()) multiSelected = flags
    }
}
