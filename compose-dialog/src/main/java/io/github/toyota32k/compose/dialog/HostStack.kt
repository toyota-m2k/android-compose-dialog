package io.github.toyota32k.compose.dialog

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ダイアログを描けるホストの一覧。
 *
 * - ホストは、置かれた画面が RESUMED になるたびに [bringToFront] で先頭（＝前面）に移る。
 * - 画面が破棄されたら [remove] で外す。PAUSED では外さない（ファイルピッカーなど別アプリの画面が上にある間も、
 *   戻ってきたときに同じホストが描き続けられるように）。
 * - 前面のホスト＝最後に RESUMED になった、まだ破棄されていないホスト。
 *
 * Android に依存しないので、単体テストできる。メインスレッドから呼ぶこと。
 */
internal class HostStack<T : Any> {
    private val entries = mutableListOf<T>()
    private val _front = MutableStateFlow<T?>(null)
    val front: StateFlow<T?> get() = _front

    val size: Int get() = entries.size

    fun bringToFront(entry: T) {
        entries.remove(entry)
        entries.add(entry)
        _front.value = entry
    }

    fun remove(entry: T) {
        if (entries.remove(entry)) {
            _front.value = entries.lastOrNull()
        }
    }
}
