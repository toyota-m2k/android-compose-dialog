package io.github.toyota32k.compose.dialog

import androidx.compose.runtime.Composable
import io.github.toyota32k.compose.dialog.UtComposeDialog.ParentVisibilityOption
import io.github.toyota32k.compose.dialog.UtComposeDialog.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UtComposeDialogTest {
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

    open class TestDialog : UtComposeDialog() {
        var allowNegative = true
        override suspend fun confirmToCompleteNegative(): Boolean = allowNegative

        @Composable
        override fun Content() {}
    }

    // region 親の隠し方

    /**
     * 親ダイアログを表示した状態で、子ダイアログを開いて status で閉じる。
     * @return (子を表示している間に親が隠れていたか, 子を閉じたあとも親が隠れているか)
     */
    private suspend fun kotlinx.coroutines.test.TestScope.parentChild(option: ParentVisibilityOption, childStatus: Status): Pair<Boolean, Boolean> {
        val parent = TestDialog()
        val child = TestDialog().apply { parentVisibilityOption = option }
        val parentJob = UtComposeTask.launch("p-${option.name}-${childStatus.name}") { showDialog(parent) }
        val childJob = UtComposeTask.launch("c-${option.name}-${childStatus.name}") { showDialog(child) }
        val hiddenWhileChild = parent.hiddenByChild
        child.complete(childStatus)
        childJob.join()
        val hiddenAfter = parent.hiddenByChild
        parent.complete(Status.POSITIVE)
        parentJob.join()
        return Pair(hiddenWhileChild, hiddenAfter)
    }

    @Test
    fun noneKeepsParentVisible() = runTest(dispatcher) {
        assertEquals(Pair(false, false), parentChild(ParentVisibilityOption.NONE, Status.POSITIVE))
    }

    @Test
    fun hideAndShowRestoresParent() = runTest(dispatcher) {
        assertEquals(Pair(true, false), parentChild(ParentVisibilityOption.HIDE_AND_SHOW, Status.POSITIVE))
        assertEquals(Pair(true, false), parentChild(ParentVisibilityOption.HIDE_AND_SHOW, Status.NEGATIVE))
    }

    @Test
    fun hideAndShowOnNegative() = runTest(dispatcher) {
        assertEquals(Pair(true, false), parentChild(ParentVisibilityOption.HIDE_AND_SHOW_ON_NEGATIVE, Status.NEGATIVE))
        assertEquals(Pair(true, true), parentChild(ParentVisibilityOption.HIDE_AND_SHOW_ON_NEGATIVE, Status.POSITIVE))
    }

    @Test
    fun hideAndShowOnPositive() = runTest(dispatcher) {
        assertEquals(Pair(true, false), parentChild(ParentVisibilityOption.HIDE_AND_SHOW_ON_POSITIVE, Status.POSITIVE))
        assertEquals(Pair(true, true), parentChild(ParentVisibilityOption.HIDE_AND_SHOW_ON_POSITIVE, Status.NEGATIVE))
    }

    @Test
    fun hideAndLeaveIt() = runTest(dispatcher) {
        assertEquals(Pair(true, true), parentChild(ParentVisibilityOption.HIDE_AND_LEAVE_IT, Status.POSITIVE))
    }

    @Test
    fun cancelledChildRestoresParentForHideAndShow() = runTest(dispatcher) {
        val parent = TestDialog()
        val parentJob = UtComposeTask.launch("pc1") { showDialog(parent) }
        val childJob = UtComposeTask.launch("pc2") { showDialog(TestDialog()) }
        assertTrue(parent.hiddenByChild)
        childJob.cancel()
        childJob.join()
        assertFalse(parent.hiddenByChild)
        parent.complete(Status.POSITIVE)
        parentJob.join()
    }

    // endregion

    // region ボタンと閉じ方

    /**
     * ダイアログを表示して action を実行し、閉じたときの status を返す。閉じなかったら UNKNOWN（後始末として強制的に閉じる）。
     */
    private suspend fun kotlinx.coroutines.test.TestScope.showAndRun(dialog: UtComposeDialog, action: (UtComposeDialog) -> Unit): Status {
        val result = async { UtComposeTask.awaitResult("run-${System.nanoTime()}") { showDialog(dialog).status } }
        action(dialog)
        if (result.isCompleted) return result.await()
        dialog.complete(Status.NEUTRAL)
        result.await()
        return Status.UNKNOWN
    }

    @Test
    fun buttonsRouteByPositiveFlag() = runTest(dispatcher) {
        assertEquals(Status.POSITIVE, showAndRun(TestDialog()) { it.onButtonTapped(UtComposeDialog.ButtonType.DONE) })
        assertEquals(Status.NEGATIVE, showAndRun(TestDialog()) { it.onButtonTapped(UtComposeDialog.ButtonType.CANCEL) })
        assertEquals(Status.POSITIVE, showAndRun(TestDialog()) { it.onButtonTapped(UtComposeDialog.ButtonType.custom("x", true)) })
    }

    @Test
    fun optionButtonClosesAsNeutralByDefault() = runTest(dispatcher) {
        assertEquals(Status.NEUTRAL, showAndRun(TestDialog()) { it.onOptionButtonTapped() })
    }

    @Test
    fun confirmToCompleteNegativeCanKeepDialogOpen() = runTest(dispatcher) {
        val dialog = TestDialog().apply { allowNegative = false }
        assertEquals(Status.UNKNOWN, showAndRun(dialog) { it.onNegative() })
    }

    @Test
    fun cancelRequestRespectsCancellableAndPositiveCancellable() = runTest(dispatcher) {
        assertEquals(Status.NEGATIVE, showAndRun(TestDialog()) { it.onCancelRequested() })
        assertEquals(Status.POSITIVE, showAndRun(TestDialog().apply { positiveCancellable = true }) { it.onCancelRequested() })
        assertEquals(Status.UNKNOWN, showAndRun(TestDialog().apply { cancellable = false }) { it.onCancelRequested() })
    }

    // endregion
}
