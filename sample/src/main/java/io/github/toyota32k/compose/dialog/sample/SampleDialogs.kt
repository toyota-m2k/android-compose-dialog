package io.github.toyota32k.compose.dialog.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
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

class InputViewModel : ViewModel() {
    val text = MutableStateFlow("")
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
        }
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
