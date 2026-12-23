package io.github.toyota32k.compose.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * 選択ボックスの共通部分。項目の一覧を縦に並べ、多いときはスクロールする。
 * 選択状態はダイアログのオブジェクトに持つので、回転しても保たれる。
 */
abstract class UtComposeSelectionBoxBase(title: String?, val items: List<String>) : UtComposeDialog() {
    init {
        if (title != null) {
            this.title = title
        } else {
            noHeader = true
        }
        invisibleBuiltInButton = false
        // 一覧は横いっぱいに広がるので、タブレットで広がりすぎないように上限を付ける
        widthOption = WidthOption.LIMIT(560)
    }

    @Composable
    override fun Content() {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .selectableGroup()
        ) {
            items.forEachIndexed { index, item -> Item(index, item) }
        }
    }

    @Composable
    protected abstract fun Item(index: Int, item: String)

    @Composable
    protected fun ItemRow(modifier: Modifier, item: String, leading: (@Composable () -> Unit)?) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
        ) {
            leading?.invoke()
            Text(
                text = item,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = if (leading != null) 8.dp else 0.dp),
            )
        }
    }
}

/**
 * 一覧から 1 つ選ぶ。項目をタップしたら、その場で POSITIVE で閉じる（OK ボタンはない）。
 * 結果は [selectedIndex]（選ばれなかったら -1）。
 */
open class UtComposeSingleSelectionBox(title: String?, items: List<String>) : UtComposeSelectionBoxBase(title, items) {
    var selectedIndex: Int = -1
        private set

    /** 項目がタップされた：選んで閉じる */
    internal fun select(index: Int) {
        if (status.finished) return
        selectedIndex = index
        complete(Status.POSITIVE)
    }

    @Composable
    override fun Item(index: Int, item: String) {
        ItemRow(
            Modifier.clickable(role = Role.Button) { select(index) },
            item,
            null,
        )
    }
}

/**
 * ラジオボタンで 1 つ選ぶ。項目をタップしても閉じず、OK ボタンで決める。
 * 結果は [selectedIndex]（-1 なら選択なし）。
 */
open class UtComposeRadioSelectionBox(title: String?, items: List<String>, initialSelection: Int) : UtComposeSelectionBoxBase(title, items) {
    var selectedIndex: Int by mutableIntStateOf(initialSelection)

    @Composable
    override fun Item(index: Int, item: String) {
        val selected = selectedIndex == index
        ItemRow(
            Modifier.selectable(selected = selected, role = Role.RadioButton) { selectedIndex = index },
            item,
        ) {
            RadioButton(selected = selected, onClick = null)
        }
    }
}

/**
 * チェックボックスで複数選ぶ。OK ボタンで決める。
 * 結果は [selectionFlags]（items と同じ長さ）。
 */
open class UtComposeMultiSelectionBox(title: String?, items: List<String>, initialSelections: BooleanArray?) : UtComposeSelectionBoxBase(title, items) {
    private val flags = mutableStateListOf<Boolean>().apply {
        addAll(items.indices.map { initialSelections?.getOrNull(it) ?: false })
    }

    val selectionFlags: BooleanArray get() = flags.toBooleanArray()

    fun isSelected(index: Int): Boolean = flags[index]
    fun setSelected(index: Int, selected: Boolean) {
        flags[index] = selected
    }

    @Composable
    override fun Item(index: Int, item: String) {
        val checked = flags[index]
        ItemRow(
            Modifier.toggleable(value = checked, role = Role.Checkbox) { flags[index] = it },
            item,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
        }
    }
}
