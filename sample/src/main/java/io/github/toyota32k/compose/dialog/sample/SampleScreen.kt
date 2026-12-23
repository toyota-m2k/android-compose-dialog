package io.github.toyota32k.compose.dialog.sample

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
            Button({ pickFile() }) { Text("ファイルを選ぶ") }
            if (isSub) {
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

private fun pickFile() {
    UtComposeTask.launch("pick") {
        val uri = openDocument()
        SampleLog.add("Picked: $uri")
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
