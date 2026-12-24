package io.github.toyota32k.compose.dialog.sample

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.toyota32k.compose.dialog.UtComposeDialog
import io.github.toyota32k.compose.dialog.UtComposeTask
import io.github.toyota32k.compose.dialog.UtDialogFrameDefaults
import io.github.toyota32k.compose.dialog.showSingleSelectionBox

/**
 * WidthOption.COMPACT（中身に合わせた幅）の確認用ダイアログ。
 */
private open class CompactDialog(title: String, private val content: @Composable () -> Unit) : UtComposeDialog() {
    init {
        this.title = title
        widthOption = WidthOption.COMPACT
        draggable = true
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() = content()
}

/** BoxWithConstraints は固有の幅を答えられない */
private class SubcomposeHeaderDialog : CompactDialog("Compact", { Fixed(320) }) {
    @Composable
    override fun Header() {
        Column {
            UtDialogFrameDefaults.Header(this@SubcomposeHeaderDialog)
            BoxWithConstraints { Text("使える幅：$maxWidth", Modifier.padding(horizontal = 16.dp)) }
        }
    }
}

@Composable
private fun Fixed(width: Int) = Text("幅 ${width}dp の中身", Modifier.width(width.dp))

private val demos: List<Pair<String, () -> UtComposeDialog>> = listOf(
    "中身 200dp（最小の幅になる）" to { CompactDialog("Compact") { Fixed(200) } },
    "中身 320dp" to { CompactDialog("Compact") { Fixed(320) } },
    "ヘッダなし・自動スクロール" to {
        CompactDialog("Compact") { Column { for (i in 1..30) Fixed(320) } }.apply {
            noHeader = true
            heightOption = UtComposeDialog.HeightOption.AUTO_SCROLL
        }
    },
    "LazyColumn 320dp" to {
        CompactDialog("Compact") { LazyColumn(Modifier.width(320.dp)) { items(40) { Text("${it + 1} 行目") } } }
    },
    "LazyColumn・高さ FULL" to {
        CompactDialog("Compact") { LazyColumn(Modifier.width(320.dp)) { items(40) { Text("${it + 1} 行目") } } }.apply {
            heightOption = UtComposeDialog.HeightOption.FULL
        }
    },
    "中身より広いタイトル" to { CompactDialog("中身より広いタイトルに合わせます") { Fixed(200) } },
    "画面より広いタイトル" to {
        CompactDialog("画面より広いタイトルは、画面の幅まで広げてから、収まるように文字を小さくします。それでも収まらなければ省略します") { Fixed(200) }
    },
    "中身より広いボタン" to {
        CompactDialog("Compact") { Fixed(200) }.apply {
            optionButtonType = UtComposeDialog.ButtonType.custom("初期値に戻す", positive = false)
            optionButtonWithAccent = true
            rightButtonType = UtComposeDialog.ButtonType.custom("保存して閉じる", positive = true)
        }
    },
    "表示中に広がる中身" to {
        CompactDialog("Compact") {
            var wide by rememberSaveable { mutableStateOf(false) }
            Column {
                Fixed(if (wide) 360 else 200)
                Button({ wide = !wide }) { Text("幅を変える") }
            }
        }
    },
    "固有の幅がないヘッダ（最大の幅になる）" to {
        SubcomposeHeaderDialog()
    },
    "fillMaxWidth の中身（最大の幅になる）" to {
        CompactDialog("Compact") { Text("fillMaxWidth", Modifier.fillMaxWidth().padding(8.dp)) }
    },
)

/**
 * 中身を選んで、COMPACT の幅を確かめる。
 */
fun showCompactDemo() {
    UtComposeTask.launch("compact") {
        val index = showSingleSelectionBox("COMPACT の幅", demos.map { it.first }, cancellable = true)
        val demo = demos.getOrNull(index) ?: return@launch
        SampleLog.add("Compact: ${showDialog(demo.second()).status}")
    }
}
