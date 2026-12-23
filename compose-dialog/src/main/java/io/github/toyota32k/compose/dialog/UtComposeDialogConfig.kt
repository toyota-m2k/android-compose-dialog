package io.github.toyota32k.compose.dialog

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 背景（ガード）の色。固定の色か、テーマ（MaterialTheme.colorScheme）から取る色。
 * android-dialog の UtDialog.GuardColor に当たる。
 */
class UtGuardColor private constructor(private val fixed: Color?, private val alpha: Float, private val fromTheme: ((ColorScheme) -> Color)?) {
    @Composable
    fun color(): Color = fixed ?: fromTheme!!(MaterialTheme.colorScheme).copy(alpha = alpha)

    companion object {
        /** android-dialog の 0xB0（約 69%） */
        private const val DEFAULT_ALPHA = 0xB0 / 255f

        val TRANSPARENT = UtGuardColor(Color.Transparent, 0f, null)
        val DIM = UtGuardColor(Color.Black.copy(alpha = DEFAULT_ALPHA), 0f, null)
        val SEE_THROUGH = UtGuardColor(Color.White.copy(alpha = DEFAULT_ALPHA), 0f, null)
        val SOLID_GRAY = UtGuardColor(Color(0xFFC1C1C1), 0f, null)
        /** Material の標準のスクリム（黒の 32%） */
        val SCRIM = UtGuardColor(Color.Black.copy(alpha = 0.32f), 0f, null)
        /** テーマの文字の色（onSurface）で暗くする */
        val THEME_DIM = theme(DEFAULT_ALPHA) { it.onSurface }
        /** テーマの背景の色（surface）で白っぽく覆う */
        val THEME_SEE_THROUGH = theme(DEFAULT_ALPHA) { it.surface }

        fun custom(color: Color) = UtGuardColor(color, 0f, null)
        fun theme(alpha: Float = DEFAULT_ALPHA, color: (ColorScheme) -> Color) = UtGuardColor(null, alpha, color)
    }
}

/**
 * どのキーボードの扱いにするか。
 */
enum class UtKeyboardAdjust {
    /** 何もしない（キーボードがダイアログに重なる） */
    NONE,
    /** ダイアログを置く領域を、キーボードの分だけ縮める（既定）。収まるダイアログは上に動き、FULL などは縮む */
    RESIZE,
    /** 領域は縮めず、ダイアログの下端がキーボードの上に来るように、ダイアログを上にずらす（大きさは変えない） */
    PAN,
}

/**
 * ダイアログ全体の既定値。アプリの起動時（Application.onCreate など）に設定する。
 * android-dialog の UtDialogConfig に当たる。
 * ダイアログのプロパティの既定値は、ダイアログを作った時点の値が使われる。
 */
object UtComposeDialogConfig {
    // region 振る舞い

    /** 表示・非表示のときにフェードするか */
    var animationEffect: Boolean = true
    var fadeInDuration: Int = 300
    var fadeOutDuration: Int = 400

    /** ヘッダのドラッグでダイアログを動かせるか（android-dialog と同じく既定は false） */
    var draggable: Boolean = false

    var displayMode: UtComposeDialog.DisplayMode = UtComposeDialog.DisplayMode.OVERLAY

    var keyboardAdjust: UtKeyboardAdjust = UtKeyboardAdjust.RESIZE

    // endregion

    // region 背景

    /** 閉じられない（cancellable = false）ダイアログの背景 */
    var defaultGuardColor: UtGuardColor = UtGuardColor.THEME_DIM

    /** 背景のタップで閉じられる（cancellable = true）ダイアログの背景 */
    var defaultGuardColorOfCancellableDialog: UtGuardColor = UtGuardColor.TRANSPARENT

    /** 中身を覆う（bodyGuardVisible）ときの色 */
    var defaultBodyGuardColor: UtGuardColor = UtGuardColor.THEME_SEE_THROUGH

    // endregion

    // region 大きさ・余白

    /** 画面の端とダイアログの間の余白（縦向き）。null なら余白なし */
    var dialogMarginOnPortrait: PaddingValues? = PaddingValues(start = 20.dp, top = 40.dp, end = 20.dp, bottom = 40.dp)

    /** 画面の端とダイアログの間の余白（横向き）。null なら余白なし */
    var dialogMarginOnLandscape: PaddingValues? = PaddingValues(start = 40.dp, top = 20.dp, end = 40.dp, bottom = 20.dp)

    /** WidthOption.COMPACT のときの最小の幅（ボタンが窮屈にならないように） */
    var compactMinWidth: Dp = 280.dp

    /** 中身のまわりの余白。null なら、スマホは 8dp、タブレット（短辺 600dp 以上）は 12dp */
    var bodyPadding: PaddingValues? = null

    // endregion

    // region 外枠の見た目

    var frameShape: Shape = RoundedCornerShape(12.dp)
    var frameTonalElevation: Dp = 6.dp
    var frameShadowElevation: Dp = 8.dp

    // endregion
}
