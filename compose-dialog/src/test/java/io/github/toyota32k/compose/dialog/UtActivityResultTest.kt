package io.github.toyota32k.compose.dialog

import androidx.activity.result.contract.ActivityResultContracts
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
class UtActivityResultTest {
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
     * タスクで block を実行し、出された ActivityResult の要求を check で確かめてから、result で完了させる。
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> TestScope.run(block: suspend UtComposeTask.() -> T, result: Any?, check: (UtActivityResultRequest<*, *>) -> Unit): T {
        val deferred = async { UtComposeTask.awaitResult("ar${seed++}", block = block) }
        val request = UtComposeTaskManager.requests.value.filterIsInstance<UtActivityResultRequest<*, *>>().single()
        check(request)
        (request as UtActivityResultRequest<Any?, Any?>).result.complete(result)
        val r = deferred.await()
        assertTrue(UtComposeTaskManager.requests.value.isEmpty())
        return r
    }

    // region ファイル

    @Test
    fun openDocumentDefaultsToAnyType() = runTest(dispatcher) {
        assertNull(run({ openDocument() }, null) { r ->
            assertTrue(r.contract is ActivityResultContracts.OpenDocument)
            assertArrayEquals(arrayOf("*/*"), r.input as Array<*>)
        })
    }

    @Test
    fun openDocumentWithTypes() = runTest(dispatcher) {
        run({ openDocument("image/png", "image/jpeg") }, null) { r ->
            assertArrayEquals(arrayOf("image/png", "image/jpeg"), r.input as Array<*>)
        }
    }

    @Test
    fun openMultipleDocumentsCancelled() = runTest(dispatcher) {
        val list = run({ openMultipleDocuments("text/plain") }, emptyList<Any>()) { r ->
            assertTrue(r.contract is ActivityResultContracts.OpenMultipleDocuments)
            assertArrayEquals(arrayOf("text/plain"), r.input as Array<*>)
        }
        assertTrue(list.isEmpty())
    }

    @Test
    fun getContent() = runTest(dispatcher) {
        run({ getContent() }, null) { r ->
            assertTrue(r.contract is ActivityResultContracts.GetContent)
            assertEquals("*/*", r.input)
        }
        run({ getMultipleContents("video/*") }, emptyList<Any>()) { r ->
            assertTrue(r.contract is ActivityResultContracts.GetMultipleContents)
            assertEquals("video/*", r.input)
        }
    }

    @Test
    fun createDocument() = runTest(dispatcher) {
        assertNull(run({ createDocument("photo.jpg", "image/jpeg") }, null) { r ->
            assertTrue(r.contract is ActivityResultContracts.CreateDocument)
            assertEquals("photo.jpg", r.input)
        })
    }

    @Test
    fun openDocumentTree() = runTest(dispatcher) {
        run({ openDocumentTree() }, null) { r ->
            assertTrue(r.contract is ActivityResultContracts.OpenDocumentTree)
            assertNull(r.input)
        }
    }

    @Test
    fun pickVisualMedia() = runTest(dispatcher) {
        run({ pickImage() }, null) { r ->
            assertTrue(r.contract is ActivityResultContracts.PickVisualMedia)
        }
        run({ pickMultipleVisualMedia(maxItems = 5) }, emptyList<Any>()) { r ->
            assertTrue(r.contract is ActivityResultContracts.PickMultipleVisualMedia)
        }
    }

    // endregion

    // region 権限

    @Test
    fun requestPermissionLaunchesWhenNotGranted() = runTest(dispatcher) {
        // 単体テストでは application がないので「与えられていない」扱い
        assertTrue(run({ requestPermission("p.CAMERA") }, true) { r ->
            assertTrue(r.contract is ActivityResultContracts.RequestPermission)
            assertEquals("p.CAMERA", r.input)
        })
        assertFalse(run({ requestPermission("p.CAMERA") }, false) {})
    }

    @Test
    fun requestPermissionsJudgesRequiredOnly() = runTest(dispatcher) {
        val ok = run({
            requestPermissions {
                add("p.A")
                add("p.B", required = false)
                addIf(false, "p.C")
                add({ null })
            }
        }, mapOf("p.A" to true, "p.B" to false)) { r ->
            assertTrue(r.contract is ActivityResultContracts.RequestMultiplePermissions)
            assertArrayEquals(arrayOf("p.A", "p.B"), r.input as Array<*>)
        }
        assertTrue(ok)
        val ng = run({ requestPermissions { add("p.A"); add("p.B", required = false) } }, mapOf("p.A" to false, "p.B" to true)) {}
        assertFalse(ng)
    }

    @Test
    fun requestPermissionsWithNothingToAskReturnsTrue() = runTest(dispatcher) {
        val ok = UtComposeTask.awaitResult("ar-empty") { requestPermissions { addIf(false, "p.A") } }
        assertTrue(ok)
        assertTrue(UtComposeTaskManager.requests.value.isEmpty())
    }

    @Test
    fun permissionRequestSkipsGranted() {
        val req = UtPermissionRequest { it == "p.GRANTED" }
            .add("p.GRANTED")
            .add("p.X", required = false)
            .add("p.X", required = true)    // どちらかが required なら required
        assertEquals(listOf("p.X"), req.permissions)
        assertFalse(req.judge(mapOf("p.X" to false)))
        assertTrue(req.judge(mapOf("p.X" to true)))
    }

    @Test
    fun permissionRequestMissingResultIsDenied() {
        val req = UtPermissionRequest { false }.add("p.A")
        // ダイアログが閉じられて結果が空のとき
        assertFalse(req.judge(emptyMap()))
    }

    // endregion
}
