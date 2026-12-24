package io.github.toyota32k.compose.dialog

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.util.UUID

/**
 * ダイアログのホスト。Activity の setContent の一番外側で、画面全体を包むように置く。
 *
 * ```
 * setContent {
 *     AppTheme {
 *         UtComposeDialogHost {
 *             MainScreen()
 *         }
 *     }
 * }
 * ```
 *
 * - 置かれた画面が RESUMED になるたびに「前面のホスト」として登録し、画面が破棄されたら外す。
 * - 前面のホストだけが、タスクからの表示要求（ダイアログ、ActivityResult）を処理する。
 *   ただし ActivityResult の結果は、ほかのホストが前面になっても、起動したホストが受け取る。
 * - Activity の基底クラスは問わない（ComponentActivity ならよい）。
 */
@Composable
fun UtComposeDialogHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val activity = LocalActivity.current as? ComponentActivity
        ?: error("UtComposeDialogHost must be placed in a ComponentActivity.")
    val hostId = rememberSaveable { UUID.randomUUID().toString() }
    val entry = remember(activity, hostId) { UtComposeTaskManager.HostEntry(activity, hostId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(entry, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                UtComposeTaskManager.bringHostToFront(entry)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            UtComposeTaskManager.removeHost(entry, finishing = activity.isFinishing && !activity.isChangingConfigurations)
        }
    }

    // 前面かどうかが変わっても保存した状態を失わないよう、条件分岐の前に作る
    val stateHolder = rememberSaveableStateHolder()
    val front by UtComposeTaskManager.frontHost.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
    val requests by UtComposeTaskManager.requests.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)

    Box(modifier.fillMaxSize()) {
        content()

        // ActivityResult は、起動したホストが前面でなくなっても（開いた画面にもホストがあると、前面が替わる）、結果が届くまで受け取り口を残す
        requests.forEach { request ->
            if (request is UtActivityResultRequest<*, *>) {
                key(request.id) { request.Launcher(entry, isFront = front === entry) }
            }
        }

        if (front === entry) {
            val dialogs = requests.filterIsInstance<UtDialogRequest>().filter { it.target(activity) }
            // WINDOW（別ウィンドウ）のダイアログより上に開くダイアログは、OVERLAY でも WINDOW で描く。
            // OVERLAY は Activity の画面の中に描くので、別ウィンドウの下に隠れてしまうため。
            var windowBelow = false
            dialogs.forEachIndexed { index, request ->
                val mode = if (windowBelow) UtComposeDialog.DisplayMode.WINDOW else request.dialog.displayMode
                if (mode == UtComposeDialog.DisplayMode.WINDOW) windowBelow = true
                key(request.id) {
                    DialogRequestLayer(request, mode, isTop = index == dialogs.lastIndex, stateHolder)
                }
            }
            ForgetClosedDialogs(dialogs, stateHolder)
        }
    }
}

@Composable
private fun DialogRequestLayer(request: UtDialogRequest, mode: UtComposeDialog.DisplayMode, isTop: Boolean, stateHolder: SaveableStateHolder) {
    val dialog = request.dialog
    val body: @Composable () -> Unit = {
        // 中身の viewModel<T>() がタスクの ViewModel を返すようにする
        CompositionLocalProvider(LocalViewModelStoreOwner provides request.task) {
            stateHolder.SaveableStateProvider(request.id) {
                UtDialogLayer(dialog)
            }
        }
    }
    when (mode) {
        UtComposeDialog.DisplayMode.OVERLAY -> {
            // cancellable でなくても戻るキーは受け取る（受け取らないと Activity まで届いて、画面が閉じてしまう）
            BackHandler(enabled = isTop) { dialog.onCancelRequested() }
            body()
        }
        UtComposeDialog.DisplayMode.WINDOW -> {
            Dialog(
                onDismissRequest = { if (isTop) dialog.onCancelRequested() },
                properties = DialogProperties(
                    dismissOnClickOutside = false,
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
                // 背景の暗さはライブラリ側（UtDialogLayer）で描くので、別ウィンドウ自体の暗さは切る（二重に暗くならないように）
                val window = (LocalView.current.parent as? DialogWindowProvider)?.window
                SideEffect { window?.setDimAmount(0f) }
                body()
            }
        }
    }
}

/**
 * 閉じたダイアログの保存状態を捨てる。
 */
@Composable
private fun ForgetClosedDialogs(dialogs: List<UtDialogRequest>, stateHolder: SaveableStateHolder) {
    val shown = remember { mutableSetOf<String>() }
    LaunchedEffect(dialogs) {
        val current = dialogs.mapTo(mutableSetOf()) { it.id }
        (shown - current).forEach { stateHolder.removeState(it) }
        shown.retainAll(current)
        shown.addAll(current)
    }
}
