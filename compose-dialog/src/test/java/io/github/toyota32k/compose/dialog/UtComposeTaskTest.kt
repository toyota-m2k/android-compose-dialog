package io.github.toyota32k.compose.dialog

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UtComposeTaskTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        // 前のテストの要求が残らないようにする
        UtComposeTaskManager.requests.value.forEach { UtComposeTaskManager.removeRequest(it) }
        Dispatchers.resetMain()
    }

    class TestDialog : UtComposeDialog() {
        var allowPositive = true
        override suspend fun confirmToCompletePositive(): Boolean = allowPositive

        @Composable
        override fun Content() {}
    }

    class TestViewModel : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    class TaskViewModel : UtComposeTaskViewModel()

    private fun dialogRequests() = UtComposeTaskManager.requests.value.filterIsInstance<UtDialogRequest>()

    // region 同じ名前のタスク

    @Test
    fun sameNameIsRejected() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var secondRan = false
        val first = UtComposeTask.launch("same") { gate.await() }
        val second = UtComposeTask.launch("same") { secondRan = true }
        assertSame(first, second)
        assertTrue(UtComposeTaskManager.isRunning("same"))
        gate.complete(Unit)
        first.join()
        assertFalse(secondRan)
        assertFalse(UtComposeTaskManager.isRunning("same"))
    }

    @Test
    fun sequentialTaskWaitsForPrevious() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        UtComposeTask.launch("seq") { gate.await(); order.add("first") }
        val second = UtComposeTask.launch("seq", allowSequential = true) { order.add("second") }
        assertTrue(order.isEmpty())
        gate.complete(Unit)
        second.join()
        assertEquals(listOf("first", "second"), order)
    }

    // endregion

    // region 結果を返す形

    @Test
    fun awaitResultReturnsValue() = runTest(dispatcher) {
        val r = UtComposeTask.awaitResult("result") { 42 }
        assertEquals(42, r)
    }

    @Test
    fun awaitResultThrowsWhenBusy() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val job = UtComposeTask.launch("busy") { gate.await() }
        try {
            UtComposeTask.awaitResult("busy") { 1 }
            fail("UtTaskBusyException expected")
        } catch (e: UtTaskBusyException) {
            assertEquals("busy", e.taskName)
        }
        gate.complete(Unit)
        job.join()
    }

    @Test
    fun awaitResultPropagatesException() = runTest(dispatcher) {
        try {
            UtComposeTask.awaitResult<Int>("error") { throw IllegalArgumentException("boom") }
            fail("exception expected")
        } catch (e: IllegalArgumentException) {
            assertEquals("boom", e.message)
        }
    }

    @Test
    fun exceptionInLaunchedTaskIsSwallowed() = runTest(dispatcher) {
        val job = UtComposeTask.launch("swallow") { throw IllegalStateException("boom") }
        job.join()
        assertFalse(job.isCancelled)
    }

    // endregion

    // region ViewModel

    @Test
    fun viewModelIsClearedWhenTaskEnds() = runTest(dispatcher) {
        lateinit var vm: TestViewModel
        UtComposeTask.launch("vm") {
            vm = createViewModel()
            assertSame(vm, createViewModel<TestViewModel>())
        }.join()
        assertTrue(vm.cleared)
    }

    @Test
    fun taskViewModelKnowsItsTask() = runTest(dispatcher) {
        var name = ""
        UtComposeTask.launch("tvm") {
            name = createViewModel<TaskViewModel>().task.name
        }.join()
        assertEquals("tvm", name)
    }

    // endregion

    // region ダイアログ

    @Test
    fun showDialogWaitsUntilCompleted() = runTest(dispatcher) {
        val dialog = TestDialog()
        val result = async { UtComposeTask.awaitResult("dlg") { showDialog(dialog).status } }
        assertEquals(1, dialogRequests().size)
        assertSame(dialog, dialogRequests().single().dialog)
        assertFalse(result.isCompleted)

        dialog.complete(UtComposeDialog.Status.NEGATIVE)
        assertEquals(UtComposeDialog.Status.NEGATIVE, result.await())
        assertTrue(dialogRequests().isEmpty())
    }

    @Test
    fun confirmToCompletePositiveCanKeepDialogOpen() = runTest(dispatcher) {
        val dialog = TestDialog().apply { allowPositive = false }
        val result = async { UtComposeTask.awaitResult("confirm") { showDialog(dialog).status } }
        dialog.onPositive()
        assertFalse(result.isCompleted)
        assertEquals(UtComposeDialog.Status.UNKNOWN, dialog.status)

        dialog.allowPositive = true
        dialog.onPositive()
        assertEquals(UtComposeDialog.Status.POSITIVE, result.await())
    }

    @Test
    fun cancellingTaskRemovesRequestAndClearsViewModel() = runTest(dispatcher) {
        lateinit var vm: TestViewModel
        val job = UtComposeTask.launch("cancel") {
            vm = createViewModel()
            showDialog(TestDialog())
        }
        assertEquals(1, dialogRequests().size)
        UtComposeTaskManager.cancel("cancel")
        job.join()
        assertTrue(dialogRequests().isEmpty())
        assertTrue(vm.cleared)
    }

    @Test
    fun dialogCanBeShownOnlyOnce() = runTest(dispatcher) {
        val dialog = TestDialog()
        val first = UtComposeTask.launch("once") { showDialog(dialog) }
        var error: Throwable? = null
        UtComposeTask.launch("once2") {
            try {
                showDialog(dialog)
            } catch (e: IllegalStateException) {
                error = e
            }
        }.join()
        assertTrue(error != null)
        dialog.complete(UtComposeDialog.Status.POSITIVE)
        first.join()
    }

    // endregion

    // region サブタスク

    @Test
    fun subTaskFromViewModelShowsDialogAndHasOwnName() = runTest(dispatcher) {
        val parentDialog = TestDialog()
        val childDialog = TestDialog()
        var childName = ""
        val parent = UtComposeTask.launch("parent") {
            val vm = createViewModel<TaskViewModel>()
            vm.launchSubTask {
                childName = name
                showDialog(childDialog)
            }
            showDialog(parentDialog)
        }
        assertEquals("parent#1", childName)
        assertEquals(2, dialogRequests().size)

        // 子を閉じても親は続く
        childDialog.complete(UtComposeDialog.Status.POSITIVE)
        assertEquals(1, dialogRequests().size)
        parentDialog.complete(UtComposeDialog.Status.POSITIVE)
        parent.join()
        assertTrue(dialogRequests().isEmpty())
    }

    @Test
    fun cancellingParentCancelsSubTask() = runTest(dispatcher) {
        val parent = UtComposeTask.launch("p2") {
            launchSubTask { showDialog(TestDialog()) }
            showDialog(TestDialog())
        }
        assertEquals(2, dialogRequests().size)
        parent.cancel()
        parent.join()
        assertTrue(dialogRequests().isEmpty())
    }

    @Test
    fun parentWaitsForLaunchedSubTask() = runTest(dispatcher) {
        val child = TestDialog()
        lateinit var vm: TestViewModel
        val parent = UtComposeTask.launch("p3") {
            vm = createViewModel()
            launchSubTask { showDialog(child) }
        }
        // 親のブロックは終わったが、サブタスクが終わるまで完了しない（ViewModel も残る）
        assertFalse(parent.isCompleted)
        assertFalse(vm.cleared)
        child.complete(UtComposeDialog.Status.POSITIVE)
        parent.join()
        assertTrue(vm.cleared)
    }

    @Test
    fun awaitSubTaskReturnsValueAndUsesOwnViewModelStore() = runTest(dispatcher) {
        var same = true
        val r = UtComposeTask.awaitResult("p4") {
            val parentVm = createViewModel<TestViewModel>()
            awaitSubTask {
                same = parentVm === createViewModel<TestViewModel>()
                name
            }
        }
        assertEquals("p4#1", r)
        assertFalse(same)
    }

    @Test
    fun confirmCanUseSubTask() = runTest(dispatcher) {
        val inner = TestDialog()
        val outer = object : UtComposeDialog() {
            override suspend fun confirmToCompletePositive(): Boolean =
                owner.awaitSubTask { showDialog(inner).status.ok }

            @Composable
            override fun Content() {}
        }
        val result = async { UtComposeTask.awaitResult("p5") { showDialog(outer).status } }
        outer.onPositive()
        assertEquals(2, dialogRequests().size)
        inner.complete(UtComposeDialog.Status.POSITIVE)
        assertEquals(UtComposeDialog.Status.POSITIVE, result.await())
    }

    // endregion

    // region ActivityResult

    @Test
    fun resultRequestFailsWhenLaunchingActivityFinishes() = runTest(dispatcher) {
        val host = Any()
        var error: Throwable? = null
        val job = UtComposeTask.launch("ar") {
            try {
                launchForResult(ActivityResultContracts.GetContent(), "*/*")
            } catch (e: UtActivityResultLostException) {
                error = e
            }
        }
        val request = UtComposeTaskManager.requests.value.filterIsInstance<UtActivityResultRequest<*, *>>().single()
        request.claim(host)
        request.claim("other")      // 前面のホストが替わっても、受け取る役は替わらない
        assertEquals(host, request.launchedBy)
        UtComposeTaskManager.failResultRequestsLaunchedBy("other")   // 別のホストでは失敗しない
        assertTrue(job.isActive)
        UtComposeTaskManager.failResultRequestsLaunchedBy(host)
        job.join()
        assertTrue(error is UtActivityResultLostException)
        assertTrue(UtComposeTaskManager.requests.value.isEmpty())
    }

    // endregion
}
