package io.github.toyota32k.compose.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1 つのダイアログを描く層：画面全体を覆う背景＋その上に置いた外枠。
 * 背景は下の画面へのタッチを止め、外枠の外がタップされたら（cancellable なら）キャンセルする。
 * IME を含む WindowInsets.safeDrawing の内側に配置するので、キーボードが出ると、残りの領域の中に収まる。
 *
 * 外枠の中のタップは、中身（TextField など）が消費しないことがあり、背景の detectTapGestures にも届く。
 * このため、タップの位置が外枠の外かどうかを座標で判定する。
 *
 * 子ダイアログに隠されている間（hiddenByChild）は、背景も含めて透明にする。
 * 描くのはやめない（作り直さない）ので、中身の状態（remember）はそのまま残る。
 */
@Composable
internal fun UtDialogLayer(dialog: UtComposeDialog) {
    val coords = remember { LayerCoordinates() }
    val hidden = dialog.hiddenByChild
    val focusManager = LocalFocusManager.current
    LaunchedEffect(hidden) {
        // 親の入力欄のキーボードが、子ダイアログの上に残らないようにする
        if (hidden) focusManager.clearFocus()
    }
    Box(
        Modifier
            .fillMaxSize()
            .alpha(if (hidden) 0f else 1f)
            .background(Color.Black.copy(alpha = 0.32f))
            .onPlaced { coords.background = it }
            .pointerInput(dialog) {
                detectTapGestures { position ->
                    if (!coords.isInFrame(position)) dialog.onCancelRequested()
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
 * 外枠：ヘッダ（タイトル・閉じるボタン）、中身、フッタ（オプション・左・右のボタン）。
 * android-dialog の dialog_frame と同じ構成。
 */
@Composable
private fun UtDialogFrame(dialog: UtComposeDialog, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // android-dialog と同じく、タブレット（幅 600dp 以上）では余白を広げる
    val bodyPadding = if (LocalConfiguration.current.smallestScreenWidthDp >= 600) 12.dp else 8.dp
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(min = 280.dp, max = 560.dp)
            .then(modifier),
    ) {
        Column {
            if (!dialog.noHeader) {
                DialogHeader(dialog)
            }
            // 中身が長いときも、ヘッダとフッタが画面に残るように、中身は残りの高さに収める（中身の側でスクロールさせる）
            Box(Modifier.weight(1f, fill = false).padding(PaddingValues(bodyPadding))) {
                dialog.Content()
            }
            if (!dialog.noFooter) {
                DialogFooter(dialog)
            }
        }
    }
}

@Composable
private fun DialogHeader(dialog: UtComposeDialog) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(colors.surfaceContainerHighest)
            .heightIn(min = 40.dp)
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
            .padding(start = 16.dp, end = if (dialog.useCompactCloseButton) 0.dp else 16.dp),
    ) {
        // android-dialog はタイトルを Viewbox で縮めて 1 行に収めていたので、文字の大きさを自動で縮める
        Text(
            dialog.title,
            color = colors.onSurface,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp),
            modifier = Modifier.weight(1f),
        )
        if (dialog.useCompactCloseButton) {
            IconButton(onClick = { dialog.onNegative() }) {
                Icon(CloseIcon, contentDescription = stringResource(R.string.ucd_close), tint = colors.onSurface)
            }
        }
    }
}

@Composable
private fun DialogFooter(dialog: UtComposeDialog) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(colors.surfaceContainer)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(Modifier.weight(1f)) {
            dialog.optionButtonType?.let { type ->
                if (dialog.optionButtonWithAccent) {
                    OutlinedButton(onClick = { dialog.onOptionButtonTapped() }, enabled = dialog.optionButtonEnabled) {
                        ButtonLabel(type)
                    }
                } else {
                    TextButton(onClick = { dialog.onOptionButtonTapped() }, enabled = dialog.optionButtonEnabled) {
                        ButtonLabel(type)
                    }
                }
            }
        }
        FooterButton(dialog, dialog.leftButtonType, dialog.leftButtonEnabled)
        FooterButton(dialog, dialog.rightButtonType, dialog.rightButtonEnabled)
    }
}

@Composable
private fun FooterButton(dialog: UtComposeDialog, type: UtComposeDialog.ButtonType?, enabled: Boolean) {
    if (type == null) {
        if (dialog.invisibleBuiltInButton) {
            // 見えないボタンの場所を空けておく（もう一方のボタンの位置が変わらないように）
            Spacer(Modifier.width(64.dp))
        }
        return
    }
    TextButton(onClick = { dialog.onButtonTapped(type) }, enabled = enabled) {
        ButtonLabel(type)
    }
}

@Composable
private fun ButtonLabel(type: UtComposeDialog.ButtonType) {
    Text(type.text(), fontWeight = if (type.positive) FontWeight.Bold else FontWeight.Normal)
}

/**
 * 閉じるボタンのアイコン（Material の close と同じ形）。
 * アイコンのライブラリに依存しないよう、ここで定義する。
 */
private val CloseIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "UcdClose",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"),
        fill = SolidColor(Color.Black),
    ).build()
}

