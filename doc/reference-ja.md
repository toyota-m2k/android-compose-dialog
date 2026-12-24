# リファレンス

<div align="right">
<a href="./reference.md">EN</a> | JA
</div>

パッケージはすべて `io.github.toyota32k.compose.dialog` です。

- [UtComposeDialogHost](#utcomposedialoghost)
- [UtComposeTask](#utcomposetask)
- [UtComposeTaskViewModel](#utcomposetaskviewmodel)
- [UtComposeTaskManager](#utcomposetaskmanager)
- [UtComposeDialog](#utcomposedialog)
- [UtComposeDialogConfig](#utcomposedialogconfig)
- [UtGuardColor](#utguardcolor)
- [メッセージボックス・選択ボックス](#メッセージボックス選択ボックス)
- [ActivityResult](#activityresult)
- [例外](#例外)

## UtComposeDialogHost

```kotlin
@Composable
fun UtComposeDialogHost(modifier: Modifier = Modifier, content: @Composable () -> Unit)
```

ダイアログを描くホストです。Activity の `setContent` の中で、画面全体を包むように置きます。Activity は `ComponentActivity` の派生である必要があります。

- 画面が RESUMED になるたびに「前面のホスト」として登録され、画面が破棄されると外されます。
- 前面のホストだけが、タスクからの表示要求（ダイアログ、ActivityResult）を処理します。ただし ActivityResult の結果は、ほかのホストが前面になっても、起動したホストが受け取ります。
- テーマ（`MaterialTheme`）の内側に置いてください。外枠の色はテーマから取られます。

## UtComposeTask

ダイアログを開いてから結果が出るまでの、ユーザー操作のひとまとまりです。Activity の作り直しの影響を受けないコルーチンの上で動きます。タスクごとに ViewModelStore を持ちます。

### タスクを始める

```kotlin
// UtComposeTask の companion object
fun launch(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> Unit): Job
suspend fun <T> awaitResult(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> T): T
```

| 関数 | 説明 |
|---|---|
| `launch` | タスクを始め、すぐに戻ります。どのスレッドから呼んでも構いません。同じ名前のタスクが実行中のとき、`allowSequential` が false なら何もせず、実行中のタスクの `Job` を返します。true なら、終わるのを待ってから始めます。タスクの中の例外はログに出して捨てます（アプリを落としません） |
| `awaitResult` | タスクを始め、終わるのを待ってブロックの戻り値を返します。同じ名前のタスクが実行中で `allowSequential` が false なら、`UtTaskBusyException` を投げます。タスクの中の例外は呼び出し側に投げられます。待っている側がキャンセルされても、タスクは続きます |

### プロパティ

| プロパティ | 説明 |
|---|---|
| `name: String` | タスクの名前。サブタスクは `親の名前#番号` |
| `parent: UtComposeTask?` | 親のタスク（サブタスクのとき） |
| `job: Job` | タスクの Job。キャンセルすると、表示中のダイアログやサブタスクも終わります |

### 関数

| 関数 | 説明 |
|---|---|
| `createViewModel<T>(): T` | タスクの ViewModelStore から ViewModel を取り出します（なければ作ります）。ダイアログの `Content()` の中では、標準の `viewModel<T>()` で同じものが取り出せます |
| `suspend showDialog(dialog, target = { true }): D` | ダイアログを表示し、閉じられるまで待って、そのダイアログを返します。`target` で、表示する Activity の条件を指定できます。前面のホストが条件に合うまで待ちます |
| `suspend showDialogOn<A>(dialog): D` | 指定したクラスの Activity が前面に来るのを待って表示します |
| `launchSubTask(block): Job` | サブタスクを始めます（待ちません）。サブタスクはこのタスクの子として動き、このタスクがキャンセルされると一緒に終わります。このタスクは、サブタスクが終わるまで完了しません |
| `suspend awaitSubTask(block): T` | サブタスクを動かし、終わるのを待って結果を返します。タスクのコルーチン（`confirmToCompletePositive` などを含む）から呼んでください |
| `suspend launchForResult(contract, input, target = { true }): O` | `ActivityResultContract` で別の画面を開き、結果を待ちます。待っている間に Activity が作り直されても、結果は新しい Activity のホストが受け取ります |

## UtComposeTaskViewModel

```kotlin
open class UtComposeTaskViewModel : ViewModel()
```

タスクに結び付く ViewModel の基底クラスです。タスクの `createViewModel()` や、ダイアログの中の `viewModel()` で作ると、`task` が設定されます。

| メンバー | 説明 |
|---|---|
| `task: UtComposeTask` | この ViewModel を持つタスク |
| `launchSubTask(block): Job` | サブタスクを始めます。ダイアログのボタンなどから、メッセージボックスや別のダイアログを開くときに使います |

## UtComposeTaskManager

タスクとホストを管理するオブジェクトです。通常は直接使いません。

| メンバー | 説明 |
|---|---|
| `application: Application?` | 最初にホストが登録されたときに設定されます |
| `isRunning(name): Boolean` | その名前のタスクが実行中か |
| `cancel(name)` | 実行中のタスクをキャンセルします。表示中のダイアログは閉じられます |

## UtComposeDialog

ダイアログの基底クラスです。`init` で設定し、`Content()` に中身を書きます。★は表示中に変えると画面に反映されるプロパティです。それ以外は表示する前（`init` など）に設定します。ダイアログのオブジェクトは Activity が作り直されても同じものが使われるので、値を保存する必要はありません。

### 外枠

| プロパティ | 既定値 | 説明 |
|---|---|---|
| `title: String` ★ | `""` | タイトル。長いときは文字が縮んで 1 行に収まります |
| `leftButtonType: ButtonType?` ★ | null | フッタの左のボタン |
| `rightButtonType: ButtonType?` ★ | null | フッタの右のボタン |
| `optionButtonType: ButtonType?` ★ | null | フッタの左端のボタン。押されると `onOptionButtonTapped()` |
| `optionButtonWithAccent` | false | オプションボタンを枠付きで表示する |
| `leftButtonEnabled` / `rightButtonEnabled` / `optionButtonEnabled` ★ | true | ボタンの有効・無効 |
| `noHeader` / `noFooter` | false | ヘッダ・フッタを表示しない |
| `useCompactCloseButton` | false | ヘッダの右端に閉じるボタン（×）を表示する。押されると `onNegative()` |
| `invisibleBuiltInButton` | true | 左右のボタンがないとき、その場所を空けておく（false なら詰める） |

`ButtonType` は、ボタンの文字と、押されたときに positive（`onPositive()`）か negative（`onNegative()`）かを表します。

| ButtonType | 文字 | 種類 |
|---|---|---|
| `OK` / `DONE` / `CLOSE` / `YES` / `POSITIVE_BACK` | OK／完了／閉じる／はい／戻る | positive |
| `CANCEL` / `NO` / `BACK` / `NEGATIVE_CLOSE` | キャンセル／いいえ／戻る／閉じる | negative |
| `ButtonType.custom(label, positive)` / `custom(@StringRes labelId, positive)` | 任意 | 指定 |

### 振る舞い

| プロパティ | 既定値 | 説明 |
|---|---|---|
| `cancellable` ★ | true | 背景のタップや戻るキーで閉じられるか |
| `positiveCancellable` | false | 背景のタップや戻るキーで閉じるとき、POSITIVE 扱いにする |
| `displayMode` | `OVERLAY` | `OVERLAY`：Activity の画面の上に重ねて描く。`WINDOW`：別ウィンドウ（Compose の `Dialog`）で描く。WINDOW のダイアログより上に開くダイアログは、自動的に WINDOW で描かれます |
| `draggable` | false | ヘッダのドラッグで動かせる |
| `clipVerticalOnDrag` / `clipHorizontalOnDrag` | true | ドラッグ中に画面内に収める。false なら、下は 50dp を残して、横は幅の半分まではみ出せる |
| `animationEffect` | true | 表示・非表示のときにフェードする |
| `parentVisibilityOption` | `HIDE_AND_SHOW` | 子として開いたとき、親をどうするか（`NONE` / `HIDE_AND_SHOW` / `HIDE_AND_SHOW_ON_NEGATIVE` / `HIDE_AND_SHOW_ON_POSITIVE` / `HIDE_AND_LEAVE_IT`） |
| `keyboardAdjust` | `RESIZE` | `RESIZE`：ダイアログを置く領域をキーボードの分だけ縮める。`PAN`：大きさを変えずに、下端がキーボードの上に来るようにずらす。`NONE`：何もしない |
| `windowInsets: @Composable () -> WindowInsets` | `safeDrawing` | ダイアログを置く領域から除く部分 |

（既定値のうち、`displayMode`、`draggable`、`animationEffect`、`keyboardAdjust` は `UtComposeDialogConfig` の値です。）

### 大きさと位置

| プロパティ | 既定値 | 説明 |
|---|---|---|
| `widthOption` | `COMPACT` | `COMPACT`：中身に合わせる（最小は `UtComposeDialogConfig.compactMinWidth`。タイトルやボタンの方が広ければ、それに合わせる。中身に `fillMaxWidth` があれば画面いっぱい）。`FULL`：画面いっぱい。`FIXED(dp)`：固定。`LIMIT(dp)`：画面いっぱいまで広げるが dp を超えない |
| `heightOption` | `COMPACT` | `COMPACT`、`FULL`、`FIXED(dp)`、`LIMIT(dp)`、`AUTO_SCROLL`（中身に合わせ、収まらなければスクロール） |
| `gravityOption` | `CENTER` | `CENTER`、`RIGHT_TOP`、`LEFT_TOP`、`CUSTOM` |
| `customPosition: DpOffset` | 0,0 | `CUSTOM` のときの位置（ダイアログの左上。領域の左上から） |
| `scrollable` | false | 外枠が中身を縦スクロールで包む。`AUTO_SCROLL` のときは常に包む |
| `bodyPadding: PaddingValues?` | null | 中身のまわりの余白。null なら `UtComposeDialogConfig.bodyPadding`（その既定はスマホ 8dp、タブレット 12dp） |
| `noDialogMargin` | false | 画面の端との余白を付けない |

「画面いっぱい」は、`windowInsets` と画面の端との余白（`UtComposeDialogConfig.dialogMarginOnPortrait` / `dialogMarginOnLandscape`）を除いた領域です。大きさは外枠全体（ヘッダとフッタを含む）に効きます。

### 背景と処理中の表示

| プロパティ | 既定値 | 説明 |
|---|---|---|
| `guardColor: UtGuardColor?` | null | 背景の色。null なら、`cancellable` なら `UtComposeDialogConfig.defaultGuardColorOfCancellableDialog`、そうでなければ `defaultGuardColor` |
| `bodyGuardColor: UtGuardColor?` | null | 中身の覆いの色。null なら `UtComposeDialogConfig.defaultBodyGuardColor` |
| `bodyGuardVisible` ★ | false | 中身を覆って操作できなくする（ヘッダとフッタは覆わない） |
| `centerProgressVisible` ★ | false | 覆いの中央に進捗リングを出す（`bodyGuardVisible` が true のときだけ見える） |
| `progressOnTitleBar` ★ | false | タイトルの右に小さな進捗リングを出す |

### 結果

| メンバー | 説明 |
|---|---|
| `status: Status` | `UNKNOWN`（表示中）、`POSITIVE`、`NEGATIVE`、`NEUTRAL`。別名：`ok`、`yes`、`positive`、`cancel`、`no`、`negative`、`neutral`、`finished` |
| `owner: UtComposeTask` | このダイアログを表示しているタスク |
| `complete(status)` | 結果を決めて閉じます。確認（`confirmToComplete～`）は行いません |
| `onPositive()` | positive のボタンで呼ばれます。`confirmToCompletePositive()` が true なら POSITIVE で閉じます |
| `onNegative()` | negative のボタン、閉じるボタン、背景のタップ、戻るキーで呼ばれます。`confirmToCompleteNegative()` が true なら NEGATIVE で閉じます |

### オーバーライドするもの

| メンバー | 説明 |
|---|---|
| `@Composable Content()` | 中身（必須）。この中の `viewModel<T>()` は、タスクの ViewModel を返します |
| `suspend confirmToCompletePositive(): Boolean` | POSITIVE で閉じてよいか。false なら閉じません |
| `suspend confirmToCompleteNegative(): Boolean` | NEGATIVE で閉じてよいか |
| `onOptionButtonTapped()` | オプションボタンが押されたとき。既定では NEUTRAL で閉じます |
| `onKeyEvent(event: KeyEvent): Boolean` | キーが押されたとき。true を返すと処理済みになります |
| `@Composable Header()` / `Footer()` | ヘッダ・フッタを差し替えます。既定のものは `UtDialogFrameDefaults.Header(this)` / `Footer(this)` で描けます |
| `@Composable BoxScope.BodyGuardContent()` | 中身の覆いの上に描くもの。既定では `centerProgressVisible` のとき進捗リング |

## UtComposeDialogConfig

ダイアログ全体の既定値です。アプリの起動時に設定します。ダイアログのプロパティの既定値は、ダイアログを作った時点の値が使われます。

| プロパティ | 既定値 | 説明 |
|---|---|---|
| `animationEffect` | true | フェードするか |
| `fadeInDuration` / `fadeOutDuration` | 300 / 400 | フェードの時間（ms） |
| `draggable` | false | ドラッグで動かせるか |
| `displayMode` | `OVERLAY` | 表示の方法 |
| `keyboardAdjust` | `RESIZE` | キーボードの扱い |
| `defaultGuardColor` | `THEME_DIM` | 閉じられないダイアログの背景 |
| `defaultGuardColorOfCancellableDialog` | `TRANSPARENT` | 閉じられるダイアログの背景 |
| `defaultBodyGuardColor` | `THEME_SEE_THROUGH` | 中身の覆いの色 |
| `dialogMarginOnPortrait` | 20, 40, 20, 40 dp | 画面の端との余白（縦向き）。null なら余白なし |
| `dialogMarginOnLandscape` | 40, 20, 40, 20 dp | 画面の端との余白（横向き） |
| `compactMinWidth` | 280dp | `WidthOption.COMPACT` の最小の幅 |
| `bodyPadding: PaddingValues?` | null | 中身のまわりの余白。null ならスマホ 8dp、タブレット（短辺 600dp 以上）12dp |
| `frameShape` | 角丸 12dp | 外枠の形 |
| `frameTonalElevation` / `frameShadowElevation` | 6dp / 8dp | 外枠の高さ |

## UtGuardColor

背景や中身の覆いの色です。固定の色か、テーマ（`MaterialTheme.colorScheme`）から取る色を指定します。

| 値 | 色 |
|---|---|
| `TRANSPARENT` | 透明 |
| `DIM` | 黒（約 69%） |
| `SEE_THROUGH` | 白（約 69%） |
| `SOLID_GRAY` | 灰色 |
| `SCRIM` | 黒（32%。Material の標準） |
| `THEME_DIM` | テーマの `onSurface`（約 69%） |
| `THEME_SEE_THROUGH` | テーマの `surface`（約 69%） |
| `custom(color)` | 任意の色 |
| `theme(alpha) { it.xxx }` | テーマの任意の色 |

## メッセージボックス・選択ボックス

`UtComposeTask` の拡張関数です。ユーザーが閉じるまでサスペンドします。title が null ならヘッダを表示しません。`@StringRes` の ID を取るオーバーロードもあります（0 は null 扱い）。

| 関数 | 戻り値 |
|---|---|
| `showConfirmMessageBox(title, message, okLabel = null, cancellable = true)` | なし。背景のタップで閉じても OK と同じ |
| `showOkCancelMessageBox(title, message, okLabel = null, cancelLabel = null, cancellable = true)` | OK なら true |
| `showYesNoMessageBox(title, message, yesLabel = null, noLabel = null, cancellable = false)` | はいなら true |
| `showThreeChoicesMessageBox(title, message, positiveLabel, neutralLabel, negativeLabel, cancellable = false)` | `Status`（NEUTRAL は左端のボタン） |
| `showSingleSelectionBox(title, items, cancellable = false)` | 選んだ位置。項目のタップで閉じます。キャンセルは -1 |
| `showRadioSelectionBox(title, items, initialSelection, okLabel = null, cancelLabel = "", cancellable = true)` | OK で選んだ位置。キャンセルは -1 |
| `showMultiSelectionBox(title, items, initialSelections, okLabel = null, cancelLabel = "", cancellable = true)` | 選択状態の配列。キャンセルは空の配列 |

- ラベルが null なら標準の文字（OK、キャンセルなど）です。
- ラジオ・複数選択の `cancelLabel` は、`""` なら標準の「キャンセル」、null ならキャンセルボタンなしです。
- `items` には `List<String>` と `Array<String>` のどちらも渡せます。
- クラスは `UtComposeMessageBox`、`UtComposeSingleSelectionBox`、`UtComposeRadioSelectionBox`、`UtComposeMultiSelectionBox` です。

## ActivityResult

`UtComposeTask` の拡張関数です。Activity に何かを登録しておく必要はありません。待っている間に Activity が作り直されても、結果を受け取れます。

| 関数 | 使う contract | 戻り値（キャンセル時） |
|---|---|---|
| `openDocument(vararg mimeTypes)` | `OpenDocument` | `Uri?`（null） |
| `openMultipleDocuments(vararg mimeTypes)` | `OpenMultipleDocuments` | `List<Uri>`（空） |
| `getContent(mimeType = "*/*")` | `GetContent` | `Uri?`（null） |
| `getMultipleContents(mimeType = "*/*")` | `GetMultipleContents` | `List<Uri>`（空） |
| `createDocument(initialFileName, mimeType = null)` | `CreateDocument` | `Uri?`（null） |
| `openDocumentTree(initialUri = null)` | `OpenDocumentTree` | `Uri?`（null） |
| `pickVisualMedia(mediaType = ImageAndVideo)` / `pickImage()` / `pickVideo()` | `PickVisualMedia` | `Uri?`（null） |
| `pickMultipleVisualMedia(mediaType = ImageAndVideo, maxItems = null)` | `PickMultipleVisualMedia` | `List<Uri>`（空） |
| `requestPermission(permission)` | `RequestPermission` | 与えられたら true |
| `requestPermissions { … }` | `RequestMultiplePermissions` | required の権限がすべて与えられたら true |

- `mimeTypes` を省略すると、すべての種類が選べます。
- `requestPermission` は、すでに与えられていれば何も表示せずに true を返します。
- `requestPermissions` のブロックでは、`add(permission, required = true)`、`addIf(condition, permission, required = true)`、`add({ permissionOrNull }, required = true)` で権限を加えます。すでに与えられている権限は要求しません。要求するものがなければ、何も表示せずに true を返します。
- `isPermissionGranted(context, permission)` で、権限が与えられているかを調べられます。
- ほかの contract は `launchForResult(contract, input)` で使えます。
- 開く画面に `UtComposeDialogHost` があってもかまいません。結果は、起動した側の Activity のホストが受け取ります。
- 起動するのは、前面のホストの画面が RESUMED のときです。Activity の `onCreate` で呼ぶと、その画面が前面に来るのを待って起動します（呼び出し元の画面からは起動しません）。

## 例外

| 例外 | 投げられるとき |
|---|---|
| `UtTaskBusyException` | `awaitResult` で、同じ名前のタスクが実行中のとき |
| `UtActivityResultLostException` | ActivityResult の結果を受け取るはずの Activity が、作り直しではなく終了したとき |
