package io.github.toyota32k.compose.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1 つのダイアログを描く層：画面全体を覆う背景＋その上に置いた外枠。
 * 背景は下の画面へのタッチを止め、外枠の外がタップされたら（cancellable なら）キャンセルする。
 * IME を含む WindowInsets.safeDrawing の内側に配置するので、キーボードが出ると、残りの領域の中に収まる。
 *
 * 外枠の中のタップは、中身（TextField など）が消費しないことがあり、背景の detectTapGestures にも届く。
 * このため、タップの位置が外枠の外かどうかを座標で判定する。
 */
@Composable
internal fun UtDialogLayer(dialog: UtComposeDialog) {
    val coords = remember { LayerCoordinates() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .onPlaced { coords.background = it }
            .pointerInput(dialog) {
                detectTapGestures { position ->
                    if (dialog.cancellable && !coords.isInFrame(position)) dialog.onNegative()
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        UtDialogPlacement(dialog) {
            UtDialogFrame(dialog, Modifier.onPlaced { coords.frame = it })
        }
    }
}

private class LayerCoordinates {
    var background: LayoutCoordinates? = null
    var frame: LayoutCoordinates? = null

    fun isInFrame(position: Offset): Boolean {
        val bg = background ?: return false
        val fr = frame ?: return false
        if (!bg.isAttached || !fr.isAttached) return false
        return bg.localBoundingBoxOf(fr).contains(position)
    }
}

/**
 * 外枠を中央（＋ドラッグによるずれ）に置く。ずれは、外枠が画面からはみ出さない範囲に収める。
 * ずれ（State）は配置の段階でだけ読むので、ドラッグ中は再コンポーズせずに再配置だけで済む。
 */
@Composable
private fun UtDialogPlacement(dialog: UtComposeDialog, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val baseX = (width - placeable.width) / 2
        val baseY = (height - placeable.height) / 2
        val limit = Offset(max(0, baseX).toFloat(), max(0, baseY).toFloat())
        dialog.offsetLimit = limit
        val o = dialog.offset
        val x = baseX + o.x.coerceIn(-limit.x, limit.x).roundToInt()
        val y = baseY + o.y.coerceIn(-limit.y, limit.y).roundToInt()
        layout(width, height) {
            placeable.place(x, y)
        }
    }
}

/**
 * 外枠：ヘッダ（左ボタン・タイトル・右ボタン）と中身。
 * android-dialog の dialog_frame と同じ構成。
 */
@Composable
private fun UtDialogFrame(dialog: UtComposeDialog, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(min = 280.dp, max = 560.dp)
            .then(modifier),
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .then(
                        if (dialog.draggable) {
                            Modifier.pointerInput(dialog) {
                                detectDragGestures { change, amount ->
                                    change.consume()
                                    dialog.dragBy(amount)
                                }
                            }
                        } else Modifier
                    )
                    .padding(horizontal = 4.dp),
            ) {
                Text(
                    dialog.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 88.dp),
                )
                dialog.leftButtonType?.let { DialogButton(it, dialog, Modifier.align(Alignment.CenterStart)) }
                dialog.rightButtonType?.let { DialogButton(it, dialog, Modifier.align(Alignment.CenterEnd)) }
            }
            HorizontalDivider()
            Box(Modifier.padding(16.dp)) {
                dialog.Content()
            }
        }
    }
}

@Composable
private fun DialogButton(type: UtComposeDialog.ButtonType, dialog: UtComposeDialog, modifier: Modifier) {
    TextButton(
        onClick = { if (type.positive) dialog.onPositive() else dialog.onNegative() },
        modifier = modifier,
    ) {
        Text(type.label, fontWeight = if (type.positive) FontWeight.Bold else FontWeight.Normal)
    }
}
