package io.github.toyota32k.compose.dialog

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import io.github.toyota32k.compose.dialog.UtComposeDialog.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class UtDisplayOptionTest {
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

    class TestDialog : UtComposeDialog() {
        @Composable
        override fun Content() {}
    }

    @Test
    fun dragIsClampedToRange() {
        val d = TestDialog()
        d.offsetMin = Offset(-10f, -20f)
        d.offsetMax = Offset(30f, 40f)
        d.dragBy(Offset(100f, 100f))
        assertEquals(Offset(30f, 40f), d.offset)
        d.dragBy(Offset(-1000f, -1000f))
        assertEquals(Offset(-10f, -20f), d.offset)
    }

    @Test
    fun dragRangeTooSmallKeepsMin() {
        // ダイアログが領域より大きいとき（max < min）は min に留める
        val d = TestDialog()
        d.offsetMin = Offset(0f, 0f)
        d.offsetMax = Offset(-50f, -50f)
        d.dragBy(Offset(10f, -10f))
        assertEquals(Offset.Zero, d.offset)
    }

    @Test
    fun configDefaultsAreUsedAtConstruction() {
        val saved = Triple(UtComposeDialogConfig.draggable, UtComposeDialogConfig.animationEffect, UtComposeDialogConfig.keyboardAdjust)
        try {
            UtComposeDialogConfig.draggable = true
            UtComposeDialogConfig.animationEffect = false
            UtComposeDialogConfig.keyboardAdjust = UtKeyboardAdjust.PAN
            val d = TestDialog()
            assertTrue(d.draggable)
            assertFalse(d.animationEffect)
            assertEquals(UtKeyboardAdjust.PAN, d.keyboardAdjust)
        } finally {
            UtComposeDialogConfig.draggable = saved.first
            UtComposeDialogConfig.animationEffect = saved.second
            UtComposeDialogConfig.keyboardAdjust = saved.third
        }
    }

    @Test
    fun defaultsMatchAndroidDialog() {
        val d = TestDialog()
        assertFalse(d.draggable)
        assertEquals(UtComposeDialog.WidthOption.COMPACT, d.widthOption)
        assertEquals(UtComposeDialog.HeightOption.COMPACT, d.heightOption)
        assertEquals(UtComposeDialog.GravityOption.CENTER, d.gravityOption)
        assertTrue(d.clipVerticalOnDrag && d.clipHorizontalOnDrag)
    }

    @Test
    fun closeDoesNotWaitWhenNotDrawn() = runTest(dispatcher) {
        val d = TestDialog()
        val job = UtComposeTask.launch("fade1") { showDialog(d) }
        d.complete(Status.POSITIVE)
        assertTrue(job.isCompleted)
    }

    @Test
    fun closeWaitsForFadeOutWhenDrawn() = runTest(dispatcher) {
        val d = TestDialog()
        val job = UtComposeTask.launch("fade2") { showDialog(d) }
        d.drawn = true      // ホストに描かれた
        d.complete(Status.POSITIVE)
        assertFalse(job.isCompleted)
        assertEquals(1, UtComposeTaskManager.requests.value.size)   // フェードアウト中は表示要求を残す
        d.notifyFadedOut()
        assertTrue(job.isCompleted)
        assertEquals(0, UtComposeTaskManager.requests.value.size)
    }

    @Test
    fun fadeOutWaitTimesOut() = runTest(dispatcher) {
        val d = TestDialog()
        val job = UtComposeTask.launch("fade3") { showDialog(d) }
        d.drawn = true
        d.complete(Status.POSITIVE)
        advanceTimeBy(UtComposeDialogConfig.fadeOutDuration + 301L)
        assertTrue(job.isCompleted)
    }

    @Test
    fun noWaitWithoutAnimation() = runTest(dispatcher) {
        val d = TestDialog().apply { animationEffect = false }
        val job = UtComposeTask.launch("fade4") { showDialog(d) }
        d.drawn = true
        d.complete(Status.POSITIVE)
        assertTrue(job.isCompleted)
    }
}
