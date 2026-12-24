package io.github.toyota32k.compose.dialog

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.toyota32k.compose.dialog.UtComposeDialog.GravityOption
import io.github.toyota32k.compose.dialog.UtComposeDialog.HeightOption
import io.github.toyota32k.compose.dialog.UtComposeDialog.WidthOption
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1 つのダイアログを描く層：画面全体を覆う背景（ガード）＋その上に置いた外枠。
 * 背景は下の画面へのタッチを止め、外枠の外がタップされたら（cancellable なら）キャンセルする。
 *
 * 外枠の中のタップは、中身（TextField など）が消費しないことがあり、背景の detectTapGestures にも届く。
 * このため、タップの位置が外枠の外かどうかを座標で判定する。
 *
 * 子ダイアログに隠されている間（hiddenByChild）と、閉じたあと（フェードアウト）は、背景も含めて透明にする。
 * 描くのはやめない（作り直さない）ので、中身の状態（remember）はそのまま残る。
 */
@Composable
internal fun UtDialogLayer(dialog: UtComposeDialog) {
    val coords = remember { LayerCoordinates() }
    val hidden = dialog.hiddenByChild
    val finished = dialog.status.finished
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    // 表示・非表示（フェード）
    val alpha = remember { Animatable(if (dialog.animationEffect && !dialog.fadedIn) 0f else 1f) }
    SideEffect { dialog.drawn = true }
    LaunchedEffect(hidden, finished) {
        val visible = !hidden && !finished
        val target = if (visible) 1f else 0f
        if (dialog.animationEffect) {
            val duration = if (visible) UtComposeDialogConfig.fadeInDuration else UtComposeDialogConfig.fadeOutDuration
            alpha.animateTo(target, tween(duration))
        } else {
            alpha.snapTo(target)
        }
        if (visible) dialog.fadedIn = true
        if (finished) dialog.notifyFadedOut()
    }

    // フォーカス：表示中はダイアログに置く（ハードウェアキーボードで下の画面を操作できないように）。
    // 隠れたら外す（親の入力欄のキーボードが、子ダイアログの上に残らないように）。
    LaunchedEffect(hidden) {
        if (hidden) {
            focusManager.clearFocus()
        } else {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val guardColor = (dialog.guardColor
        ?: if (dialog.cancellable) UtComposeDialogConfig.defaultGuardColorOfCancellableDialog else UtComposeDialogConfig.defaultGuardColor
        ).color()

    // ダイアログを置く領域：画面から windowInsets（キーボードを除く）と余白を除いたところ
    val density = LocalDensity.current
    val insets = dialog.windowInsets().exclude(WindowInsets.ime)
    val margin = dialogMargin(dialog)
    val keyboard = dialog.keyboardAdjust
    // PAN のとき、キーボードが領域に重なる高さ（px）
    val imeOverlap = if (keyboard == UtKeyboardAdjust.PAN) {
        max(0, WindowInsets.ime.getBottom(density) - insets.getBottom(density) - with(density) { margin.calculateBottomPadding().roundToPx() })
    } else 0

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(guardColor)
            .onPlaced { coords.background = it }
            .pointerInput(dialog) {
                detectTapGestures { position ->
                    if (!coords.isInFrame(position)) dialog.onCancelRequested()
                }
            }
            .windowInsetsPadding(insets)
            .then(if (keyboard == UtKeyboardAdjust.RESIZE) Modifier.windowInsetsPadding(WindowInsets.ime) else Modifier)
            .padding(margin)
    ) {
        UtDialogPlacement(dialog, imeOverlap) {
            UtDialogFrame(
                dialog,
                Modifier
                    .onPlaced { coords.frame = it }
                    .onKeyEvent { dialog.onKeyEvent(it) }
                    .focusRequester(focusRequester)
                    .focusable(),
            )
        }
    }
}

@Composable
private fun dialogMargin(dialog: UtComposeDialog): PaddingValues {
    if (dialog.noDialogMargin) return PaddingValues(0.dp)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val margin = if (landscape) UtComposeDialogConfig.dialogMarginOnLandscape else UtComposeDialogConfig.dialogMarginOnPortrait
    return margin ?: PaddingValues(0.dp)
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
 * 外枠を gravityOption で決まる位置（＋ドラッグによるずれ）に置く。ずれは clipXxxOnDrag に従って、画面内に収める。
 * ずれ（State）は配置の段階でだけ読むので、ドラッグ中は再コンポーズせずに再配置だけで済む。
 * @param imeOverlap keyboardAdjust = PAN のとき、キーボードが領域の下に重なる高さ（px）。ダイアログの下端がその上に来るようにずらす。
 */
@Composable
private fun UtDialogPlacement(dialog: UtComposeDialog, imeOverlap: Int, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val pw = placeable.width
        val ph = placeable.height
        val baseX: Int
        val baseY: Int
        when (dialog.gravityOption) {
            GravityOption.CENTER -> { baseX = (width - pw) / 2; baseY = (height - ph) / 2 }
            GravityOption.RIGHT_TOP -> { baseX = width - pw; baseY = 0 }
            GravityOption.LEFT_TOP -> { baseX = 0; baseY = 0 }
            GravityOption.CUSTOM -> {
                baseX = dialog.customPosition.x.roundToPx().coerceIn(0, max(0, width - pw))
                baseY = dialog.customPosition.y.roundToPx().coerceIn(0, max(0, height - ph))
            }
        }
        // ずらせる範囲
        val minX = if (dialog.clipHorizontalOnDrag) -baseX else -baseX - pw / 2
        val maxX = if (dialog.clipHorizontalOnDrag) width - pw - baseX else width - pw / 2 - baseX
        val minY = -baseY
        val maxY = if (dialog.clipVerticalOnDrag) height - ph - baseY else height - 50.dp.roundToPx() - baseY
        dialog.offsetMin = Offset(minX.toFloat(), minY.toFloat())
        dialog.offsetMax = Offset(maxX.toFloat(), maxY.toFloat())
        val o = dialog.clampOffset(dialog.offset)
        val x = baseX + o.x.roundToInt()
        var y = baseY + o.y.roundToInt()
        if (imeOverlap > 0) {
            // 下端をキーボードの上に。ただし上端は領域の上端より上にしない
            y = max(0, minOf(y, height - imeOverlap - ph))
        }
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
    Surface(
        shape = UtComposeDialogConfig.frameShape,
        color = colors.surface,
        tonalElevation = UtComposeDialogConfig.frameTonalElevation,
        shadowElevation = UtComposeDialogConfig.frameShadowElevation,
        modifier = Modifier
            .then(widthModifier(dialog.widthOption))
            .then(heightModifier(dialog.heightOption))
            .then(modifier),
    ) {
        FrameLayout(
            compactWidth = dialog.widthOption == WidthOption.COMPACT,
            fillHeight = when (dialog.heightOption) {
                HeightOption.COMPACT, HeightOption.AUTO_SCROLL -> false
                else -> true
            },
            header = { if (!dialog.noHeader) dialog.Header() },
            body = { DialogBody(dialog) },
            footer = { if (!dialog.noFooter) dialog.Footer() },
        )
    }
}

/**
 * ヘッダ・中身・フッタを縦に並べる。中身は、ヘッダとフッタが画面に残るように、残りの高さに収める。
 *
 * ヘッダとフッタは、与えられた幅いっぱいに広がる（タイトルやオプションボタンの場所が weight を持つ）。
 * Column で並べると外枠もそれに引かれて画面の幅になるので、[compactWidth] のときは先に中身の幅を測り、
 * ヘッダとフッタをそれに揃える。タイトルやボタンの方が広ければ、それが収まる幅まで広げる。
 *
 * 中身には LazyColumn など、固有の幅（intrinsic）を答えられないものが来るので、固有の幅はヘッダとフッタにだけ尋ねる。
 * Header() / Footer() のオーバーライドにそのようなものが含まれていたら、使える幅いっぱいにする。
 *
 * @param fillHeight true なら中身で残りの高さを埋める。false なら中身の高さに合わせる。
 */
@Composable
private fun FrameLayout(
    compactWidth: Boolean,
    fillHeight: Boolean,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    Layout(contents = listOf(header, body, footer)) { (headers, bodies, footers), constraints ->
        val bars = headers + footers
        val maxWidth = constraints.maxWidth
        val maxHeight = constraints.maxHeight
        fun measureBody(minWidth: Int, maxWidth: Int, barsHeight: Int): Placeable {
            val rest = max(0, maxHeight - barsHeight)
            return bodies.single().measure(Constraints(minWidth, maxWidth, if (fillHeight) rest else 0, rest))
        }
        fun measureBars(measurables: List<Measurable>, width: Int): List<Placeable> =
            measurables.map { it.measure(Constraints(maxWidth = width, maxHeight = maxHeight)) }

        // ヘッダとフッタが収まる幅（null: 中身に合わせない）
        val barsWidth = if (compactWidth) {
            try {
                bars.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
            } catch (_: IllegalStateException) {
                null
            }
        } else null

        val width: Int
        val headerPlaceables: List<Placeable>
        val footerPlaceables: List<Placeable>
        val bodyPlaceable: Placeable
        if (barsWidth != null) {
            val minWidth = barsWidth.coerceIn(constraints.minWidth, maxWidth)
            // 幅が決まる前なので、最も狭いときの高さを見込んでおく
            bodyPlaceable = measureBody(minWidth, maxWidth, bars.sumOf { it.minIntrinsicHeight(minWidth) })
            width = bodyPlaceable.width.coerceIn(minWidth, maxWidth)
            headerPlaceables = measureBars(headers, width)
            footerPlaceables = measureBars(footers, width)
        } else {
            width = maxWidth
            headerPlaceables = measureBars(headers, width)
            footerPlaceables = measureBars(footers, width)
            bodyPlaceable = measureBody(width, width, (headerPlaceables + footerPlaceables).sumOf { it.height })
        }

        val placeables = headerPlaceables + bodyPlaceable + footerPlaceables
        val height = placeables.sumOf { it.height }.coerceIn(constraints.minHeight, maxHeight)
        layout(width, height) {
            var y = 0
            for (p in placeables) {
                p.placeRelative(0, y)
                y += p.height
            }
        }
    }
}

private fun widthModifier(option: WidthOption): Modifier = when (option) {
    WidthOption.COMPACT -> Modifier.widthIn(min = UtComposeDialogConfig.compactMinWidth)
    WidthOption.FULL -> Modifier.fillMaxWidth()
    is WidthOption.FIXED -> Modifier.width(option.width.dp)
    is WidthOption.LIMIT -> Modifier.widthIn(max = option.width.dp).fillMaxWidth()
}

private fun heightModifier(option: HeightOption): Modifier = when (option) {
    HeightOption.COMPACT, HeightOption.AUTO_SCROLL -> Modifier
    HeightOption.FULL -> Modifier.fillMaxHeight()
    is HeightOption.FIXED -> Modifier.height(option.height.dp)
    is HeightOption.LIMIT -> Modifier.heightIn(max = option.height.dp).fillMaxHeight()
}

/**
 * 中身の領域。
 */
@Composable
private fun DialogBody(dialog: UtComposeDialog) {
    val scroll = dialog.scrollable || dialog.heightOption == HeightOption.AUTO_SCROLL
    val padding = dialog.bodyPadding ?: UtComposeDialogConfig.bodyPadding
        // android-dialog と同じく、タブレット（短辺 600dp 以上）では余白を広げる
        ?: PaddingValues(if (LocalConfiguration.current.smallestScreenWidthDp >= 600) 12.dp else 8.dp)
    Box {
        Box(
            Modifier
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(padding)
        ) {
            dialog.Content()
        }
        if (dialog.bodyGuardVisible) {
            val color = (dialog.bodyGuardColor ?: UtComposeDialogConfig.defaultBodyGuardColor).color()
            Box(
                Modifier
                    .matchParentSize()
                    .background(color)
                    // 中身への操作を止める
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
            ) {
                with(dialog) { BodyGuardContent() }
            }
        }
    }
}

/**
 * 既定のヘッダとフッタ。UtComposeDialog の Header() / Footer() をオーバーライドして、何かを足すときに使う。
 */
object UtDialogFrameDefaults {
    /**
     * タイトル、タイトルバーの進捗リング、閉じるボタン（×）。ドラッグでダイアログを動かす。
     */
    @Composable
    fun Header(dialog: UtComposeDialog) {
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
                // 表示の大きさは autoSize が決める。これは、外枠の幅を決めるための固有の幅の計算に使われる
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp),
                modifier = Modifier.weight(1f),
            )
            if (dialog.progressOnTitleBar) {
                CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
            }
            if (dialog.useCompactCloseButton) {
                IconButton(onClick = { dialog.onNegative() }) {
                    Icon(CloseIcon, contentDescription = stringResource(R.string.ucd_close), tint = colors.onSurface)
                }
            }
        }
    }

    /**
     * 左端のオプションボタン、左右のボタン。
     */
    @Composable
    fun Footer(dialog: UtComposeDialog) {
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
