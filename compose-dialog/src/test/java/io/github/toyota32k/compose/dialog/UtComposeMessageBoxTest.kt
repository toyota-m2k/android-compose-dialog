package io.github.toyota32k.compose.dialog

import io.github.toyota32k.compose.dialog.UtComposeDialog.ButtonType
import io.github.toyota32k.compose.dialog.UtComposeDialog.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UtComposeMessageBoxTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        UtComposeTaskManager.requests.value.forEach { UtComposeTaskManager.removeRequest(it) }
        Dispatchers.resetMain()
    }

    private var seed = 0

    /**
     * タスクで block を実行し、表示されたダイアログに operate をしてから、結果を返す。
     */
    private suspend fun <T> TestScope.run(block: suspend UtComposeTask.() -> T, operate: (UtComposeDialog) -> Unit): T {
        val result = async { UtComposeTask.awaitResult("mb${seed++}", block = block) }
        val dialog = UtComposeTaskManager.topDialog() ?: error("no dialog")
        operate(dialog)
        return result.await()
    }

    // region メッセージボックス

    @Test
    fun confirmHasOnlyOkButton() = runTest(dispatcher) {
        run({ showConfirmMessageBox("t", "m") }) { d ->
            assertEquals(ButtonType.OK, d.rightButtonType)
            assertNull(d.leftButtonType)
            assertNull(d.optionButtonType)
            assertEquals("t", d.title)
            assertFalse(d.noHeader)
            d.onButtonTapped(d.rightButtonType!!)
        }
    }

    @Test
    fun confirmCancelledByBackground() = runTest(dispatcher) {
        var dialog: UtComposeDialog? = null
        run({ showConfirmMessageBox(null, "m") }) { d ->
            dialog = d
            assertTrue(d.noHeader)
            d.onCancelRequested()
        }
        assertEquals(Status.POSITIVE, dialog!!.status)
    }

    @Test
    fun okCancel() = runTest(dispatcher) {
        assertTrue(run({ showOkCancelMessageBox("t", "m") }) { it.onButtonTapped(it.rightButtonType!!) })
        assertFalse(run({ showOkCancelMessageBox("t", "m") }) { it.onButtonTapped(it.leftButtonType!!) })
        assertFalse(run({ showOkCancelMessageBox("t", "m") }) { it.onCancelRequested() })
    }

    @Test
    fun okCancelCustomLabels() = runTest(dispatcher) {
        run({ showOkCancelMessageBox("t", "m", okLabel = "Go", cancelLabel = "Stop") }) { d ->
            assertEquals(ButtonType.custom("Go", true), d.rightButtonType)
            assertEquals(ButtonType.custom("Stop", false), d.leftButtonType)
            d.complete(Status.NEGATIVE)
        }
    }

    @Test
    fun yesNoIsNotCancellableByDefault() = runTest(dispatcher) {
        assertTrue(run({ showYesNoMessageBox("t", "m") }) { d ->
            assertEquals(ButtonType.YES, d.rightButtonType)
            assertEquals(ButtonType.NO, d.leftButtonType)
            d.onCancelRequested()       // 無視される
            assertFalse(d.status.finished)
            d.onButtonTapped(d.rightButtonType!!)
        })
        assertFalse(run({ showYesNoMessageBox("t", "m") }) { it.onButtonTapped(it.leftButtonType!!) })
    }

    @Test
    fun threeChoices() = runTest(dispatcher) {
        fun show(op: (UtComposeDialog) -> Unit) = suspend { run({ showThreeChoicesMessageBox("t", "m", "Retry", "Skip", "Abort") }, op) }
        assertEquals(Status.POSITIVE, show { it.onButtonTapped(it.rightButtonType!!) }())
        assertEquals(Status.NEGATIVE, show { it.onButtonTapped(it.leftButtonType!!) }())
        assertEquals(Status.NEUTRAL, show { d ->
            assertEquals(ButtonType.custom("Skip", false), d.optionButtonType)
            d.onOptionButtonTapped()
        }())
    }

    // endregion

    // region 選択ボックス

    @Test
    fun singleSelectionHasNoButtons() = runTest(dispatcher) {
        val index = run({ showSingleSelectionBox("t", arrayOf("a", "b", "c")) }) { d ->
            assertNull(d.rightButtonType)
            assertNull(d.leftButtonType)
            assertFalse(d.cancellable)
            (d as UtComposeSingleSelectionBox).select(2)
        }
        assertEquals(2, index)
    }

    @Test
    fun singleSelectionCancelled() = runTest(dispatcher) {
        assertEquals(-1, run({ showSingleSelectionBox("t", arrayOf("a", "b"), cancellable = true) }) { it.onCancelRequested() })
    }

    @Test
    fun radioSelection() = runTest(dispatcher) {
        val index = run({ showRadioSelectionBox("t", arrayOf("a", "b", "c"), 1) }) { d ->
            d as UtComposeRadioSelectionBox
            assertEquals(1, d.selectedIndex)
            assertEquals(ButtonType.OK, d.rightButtonType)
            assertEquals(ButtonType.CANCEL, d.leftButtonType)
            d.selectedIndex = 0
            d.onButtonTapped(d.rightButtonType!!)
        }
        assertEquals(0, index)
        assertEquals(-1, run({ showRadioSelectionBox("t", arrayOf("a", "b"), 1) }) { it.onButtonTapped(it.leftButtonType!!) })
    }

    @Test
    fun radioSelectionWithoutCancelButton() = runTest(dispatcher) {
        run({ showRadioSelectionBox("t", arrayOf("a"), 0, okLabel = "Set", cancelLabel = null) }) { d ->
            assertEquals(ButtonType.custom("Set", true), d.rightButtonType)
            assertNull(d.leftButtonType)
            d.complete(Status.POSITIVE)
        }
    }

    @Test
    fun multiSelection() = runTest(dispatcher) {
        val flags = run({ showMultiSelectionBox("t", arrayOf("a", "b", "c"), booleanArrayOf(true)) }) { d ->
            d as UtComposeMultiSelectionBox
            // 足りない分は false
            assertArrayEquals(booleanArrayOf(true, false, false), d.selectionFlags)
            d.setSelected(0, false)
            d.setSelected(2, true)
            d.onButtonTapped(d.rightButtonType!!)
        }
        assertArrayEquals(booleanArrayOf(false, false, true), flags)
    }

    @Test
    fun multiSelectionCancelledReturnsEmpty() = runTest(dispatcher) {
        val flags = run({ showMultiSelectionBox("t", arrayOf("a", "b"), null) }) { d ->
            (d as UtComposeMultiSelectionBox).setSelected(1, true)
            d.onCancelRequested()
        }
        assertEquals(0, flags.size)
    }

    // endregion
}
