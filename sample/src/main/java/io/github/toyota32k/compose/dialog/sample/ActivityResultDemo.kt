package io.github.toyota32k.compose.dialog.sample

import android.Manifest
import android.net.Uri
import io.github.toyota32k.compose.dialog.UtComposeTask
import io.github.toyota32k.compose.dialog.UtComposeTaskManager
import io.github.toyota32k.compose.dialog.createDocument
import io.github.toyota32k.compose.dialog.getContent
import io.github.toyota32k.compose.dialog.openDocument
import io.github.toyota32k.compose.dialog.openDocumentTree
import io.github.toyota32k.compose.dialog.openMultipleDocuments
import io.github.toyota32k.compose.dialog.pickImage
import io.github.toyota32k.compose.dialog.requestPermission
import io.github.toyota32k.compose.dialog.requestPermissions
import io.github.toyota32k.compose.dialog.showConfirmMessageBox
import io.github.toyota32k.compose.dialog.showSingleSelectionBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ActivityResult の拡張関数を選んで試す。
 */
fun activityResultDemo() {
    UtComposeTask.launch("activityResult") {
        val items = listOf(
            "openDocument（テキストを読む）",
            "openMultipleDocuments",
            "getContent",
            "createDocument（テキストを書く）",
            "openDocumentTree",
            "pickImage",
            "requestPermission（カメラ）",
            "requestPermissions（カメラ＋マイク任意）",
            "SubActivity（ホストあり）の結果",
            "SubActivity の onCreate で権限",
        )
        when (showSingleSelectionBox("ActivityResult", items, cancellable = true)) {
            0 -> openDocument("text/plain")?.let { uri ->
                val text = readText(uri)
                SampleLog.add("openDocument: $uri")
                showConfirmMessageBox("読んだ内容", text)
            } ?: SampleLog.add("openDocument: cancelled")
            1 -> SampleLog.add("openMultipleDocuments: ${openMultipleDocuments().size} files")
            2 -> SampleLog.add("getContent: ${getContent()}")
            3 -> createDocument("ucd-sample.txt", "text/plain")?.let { uri ->
                writeText(uri, "android-compose-dialog から書いたファイル")
                SampleLog.add("createDocument: $uri")
            } ?: SampleLog.add("createDocument: cancelled")
            4 -> SampleLog.add("openDocumentTree: ${openDocumentTree()}")
            5 -> SampleLog.add("pickImage: ${pickImage()}")
            6 -> SampleLog.add("requestPermission: ${requestPermission(Manifest.permission.CAMERA)}")
            7 -> SampleLog.add("requestPermissions: ${requestPermissions {
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.RECORD_AUDIO, required = false)
            }}")
            8 -> SampleLog.add("SubActivity: ${launchForResult(SubActivity.Contract(), false)}")
            9 -> SampleLog.add("SubActivity: ${launchForResult(SubActivity.Contract(), true)}")
            else -> {}
        }
    }
}

private suspend fun readText(uri: Uri): String = withContext(Dispatchers.IO) {
    val resolver = UtComposeTaskManager.application!!.contentResolver
    resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(500) } ?: ""
}

private suspend fun writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
    val resolver = UtComposeTaskManager.application!!.contentResolver
    resolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(text) }
}
