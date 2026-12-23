package io.github.toyota32k.compose.dialog

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia

/*
 * ActivityResult を使う処理（ファイルの選択、権限の要求など）を、タスクから suspend 関数で呼ぶための拡張関数。
 * android-dialog の UtActivityBroker（UtXxxFilePicker、UtPermissionBroker）に当たる。
 * Activity に broker を登録しておく必要はない（ホストが要求ごとにランチャーを用意する）。
 *
 * 名前は ActivityResultContracts の名前に合わせた。android-dialog との対応：
 *
 * | android-dialog                          | このライブラリ                 |
 * |-----------------------------------------|-------------------------------|
 * | UtOpenFilePicker.selectFile             | openDocument                  |
 * | UtOpenMultiFilePicker.selectFiles       | openMultipleDocuments         |
 * | UtOpenReadOnlyFilePicker.selectFile     | getContent                    |
 * | UtOpenReadOnlyMultiFilePicker.selectFiles | getMultipleContents         |
 * | UtCreateFilePicker.selectFile           | createDocument                |
 * | UtDirectoryPicker.selectDirectory       | openDocumentTree              |
 * | UtMediaFilePicker.selectMediaFile など   | pickVisualMedia / pickImage / pickVideo |
 * | UtPermissionBroker.requestPermission    | requestPermission             |
 * | UtMultiPermissionsBroker.Request        | requestPermissions { add(...) } |
 *
 * いずれも、待っている間に Activity が作り直されても結果を受け取れる（launchForResult と同じ）。
 */

private const val ANY_TYPE = "*/*"

// region ファイル

/**
 * ファイルを開く（読み書きできる。ACTION_OPEN_DOCUMENT）。キャンセルされたら null。
 * @param mimeTypes 選べるファイルの種類。省略したらすべて。
 */
suspend fun UtComposeTask.openDocument(vararg mimeTypes: String): Uri? =
    launchForResult(ActivityResultContracts.OpenDocument(), mimeTypesOrAny(mimeTypes))

/**
 * ファイルを複数開く（ACTION_OPEN_DOCUMENT）。キャンセルされたら空のリスト。
 */
suspend fun UtComposeTask.openMultipleDocuments(vararg mimeTypes: String): List<Uri> =
    launchForResult(ActivityResultContracts.OpenMultipleDocuments(), mimeTypesOrAny(mimeTypes))

/**
 * ファイルの中身を読む（読み取り専用。ACTION_GET_CONTENT）。キャンセルされたら null。
 */
suspend fun UtComposeTask.getContent(mimeType: String = ANY_TYPE): Uri? =
    launchForResult(ActivityResultContracts.GetContent(), mimeType)

/**
 * ファイルの中身を複数読む（読み取り専用。ACTION_GET_CONTENT）。キャンセルされたら空のリスト。
 */
suspend fun UtComposeTask.getMultipleContents(mimeType: String = ANY_TYPE): List<Uri> =
    launchForResult(ActivityResultContracts.GetMultipleContents(), mimeType)

/**
 * 保存先のファイルを作る（ACTION_CREATE_DOCUMENT）。キャンセルされたら null。
 * @param initialFileName 最初に表示するファイル名
 * @param mimeType 作るファイルの種類。null なら種類を指定しない（すべて）。
 */
suspend fun UtComposeTask.createDocument(initialFileName: String, mimeType: String? = null): Uri? =
    launchForResult(ActivityResultContracts.CreateDocument(mimeType ?: ANY_TYPE), initialFileName)

/**
 * フォルダを選ぶ（ACTION_OPEN_DOCUMENT_TREE）。キャンセルされたら null。
 * @param initialUri 最初に表示する場所（指定できる端末だけ）
 */
suspend fun UtComposeTask.openDocumentTree(initialUri: Uri? = null): Uri? =
    launchForResult(ActivityResultContracts.OpenDocumentTree(), initialUri)

private fun mimeTypesOrAny(mimeTypes: Array<out String>): Array<String> =
    if (mimeTypes.isEmpty()) arrayOf(ANY_TYPE) else arrayOf(*mimeTypes)

// endregion

// region 写真と動画

/**
 * 写真や動画を選ぶ（Photo Picker）。キャンセルされたら null。
 * @param mediaType PickVisualMedia.ImageAndVideo（既定）/ ImageOnly / VideoOnly / SingleMimeType(...)
 */
suspend fun UtComposeTask.pickVisualMedia(mediaType: PickVisualMedia.VisualMediaType = PickVisualMedia.ImageAndVideo): Uri? =
    launchForResult(PickVisualMedia(), PickVisualMediaRequest.Builder().setMediaType(mediaType).build())

suspend fun UtComposeTask.pickImage(): Uri? = pickVisualMedia(PickVisualMedia.ImageOnly)
suspend fun UtComposeTask.pickVideo(): Uri? = pickVisualMedia(PickVisualMedia.VideoOnly)

/**
 * 写真や動画を複数選ぶ（Photo Picker）。キャンセルされたら空のリスト。
 * @param maxItems 選べる数の上限（2 以上）。null なら端末の上限
 */
suspend fun UtComposeTask.pickMultipleVisualMedia(
    mediaType: PickVisualMedia.VisualMediaType = PickVisualMedia.ImageAndVideo,
    maxItems: Int? = null,
): List<Uri> =
    launchForResult(
        if (maxItems != null) ActivityResultContracts.PickMultipleVisualMedia(maxItems) else ActivityResultContracts.PickMultipleVisualMedia(),
        PickVisualMediaRequest.Builder().setMediaType(mediaType).build(),
    )

// endregion

// region 権限

/**
 * 権限が与えられているか。
 */
fun isPermissionGranted(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * 権限を要求する。すでに与えられていれば、何も表示せずに true を返す。
 * @return 与えられたら true
 */
suspend fun UtComposeTask.requestPermission(permission: String): Boolean {
    if (isPermissionGranted(permission)) return true
    return launchForResult(ActivityResultContracts.RequestPermission(), permission)
}

/**
 * 複数の権限をまとめて要求する。
 * ```
 * val ok = requestPermissions {
 *     add(Manifest.permission.CAMERA)
 *     add(Manifest.permission.RECORD_AUDIO, required = false)
 *     addIf(Build.VERSION.SDK_INT >= 33, Manifest.permission.POST_NOTIFICATIONS)
 * }
 * ```
 * すでに与えられている権限は要求しない。要求するものがなければ、何も表示せずに true を返す。
 * @return required = true の権限がすべて与えられたら true
 */
suspend fun UtComposeTask.requestPermissions(build: UtPermissionRequest.() -> Unit): Boolean {
    val request = UtPermissionRequest { isPermissionGranted(it) }.apply(build)
    if (request.permissions.isEmpty()) return true
    val result = launchForResult(ActivityResultContracts.RequestMultiplePermissions(), request.permissions.toTypedArray())
    return request.judge(result)
}

private fun isPermissionGranted(permission: String): Boolean {
    val context = UtComposeTaskManager.application ?: return false
    return isPermissionGranted(context, permission)
}

/**
 * requestPermissions で要求する権限の一覧。android-dialog の UtMultiPermissionsBroker.Request に当たる。
 */
class UtPermissionRequest internal constructor(private val isGranted: (String) -> Boolean) {
    private val required = linkedMapOf<String, Boolean>()

    /** 要求する権限（すでに与えられているものは含まない） */
    val permissions: List<String> get() = required.keys.toList()

    /**
     * 権限を加える。
     * @param required false なら、与えられなくても全体を失敗にしない（あれば使う、という権限）
     */
    fun add(permission: String, required: Boolean = true): UtPermissionRequest {
        if (!isGranted(permission)) {
            // 同じ権限が 2 回加えられたら、どちらかが required なら required
            this.required[permission] = (this.required[permission] ?: false) || required
        }
        return this
    }

    fun addIf(condition: Boolean, permission: String, required: Boolean = true): UtPermissionRequest {
        if (condition) add(permission, required)
        return this
    }

    /** permission が null なら何もしない（OS のバージョンによって要る・要らないが変わる権限のため） */
    fun add(permission: () -> String?, required: Boolean = true): UtPermissionRequest {
        permission()?.let { add(it, required) }
        return this
    }

    /** required の権限がすべて与えられたか */
    internal fun judge(result: Map<String, Boolean>): Boolean =
        required.all { (permission, req) -> !req || result[permission] == true }
}

// endregion
