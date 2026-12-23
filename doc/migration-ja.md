# android-dialog からの移行

<div align="right">
<a href="./migration.md">EN</a> | JA
</div>

[android-dialog](https://github.com/toyota-m2k/android-dialog)（UtDialog）を使っているアプリを、Compose に移すときの対応表と進め方です。

## 1. 考え方の違い

| | android-dialog | android-compose-dialog |
|---|---|---|
| ダイアログ | DialogFragment（`UtDialog`） | ホストが描く Composable（`UtComposeDialog`） |
| 中身 | `createBodyView()` で View を作る | `@Composable fun Content()` |
| 設定 | `preCreateBodyView()` で設定し、`by bundle.xxx` で保存 | `init` で設定する。ダイアログのオブジェクトがタスクの側にあり作り直されないので、保存は不要 |
| Activity | `UtMortalActivity`（AppCompatActivity）を継承する | 任意の `ComponentActivity` に `UtComposeDialogHost { }` を置く |
| タスク | `UtImmortalTask.launchTask { }` | `UtComposeTask.launch(name) { }` |
| ViewModel | `UtDialogViewModel` を `createViewModel` で作り、ダイアログで `getViewModel()` | 任意の ViewModel（推奨は `UtComposeTaskViewModel`）を `createViewModel` で作り、ダイアログで標準の `viewModel()` |
| データの表示 | android-binding の Binder | `collectAsState()` |
| ファイル選択・権限 | `UtActivityBroker` を Activity に登録する | タスクの拡張関数を呼ぶだけ |

## 2. 2 つのライブラリの共存

移行中は、同じアプリに両方を入れて構いません。

- `UtMortalActivity` を継承したままの Activity に、`setContent { UtComposeDialogHost { … } }` を置けます。2 つの仕組みは互いに干渉しません。
- メッセージボックスの関数は同じ名前ですが、レシーバが違う（`IUtImmortalTask` と `UtComposeTask`）ので、両方を import しても衝突しません。
- ただし、古いタスク（`UtImmortalTask`）の中から新しいダイアログは表示できません。逆も同じです。ダイアログを移すときは、それを呼び出している `launchTask` も新しい API に書き換えてください。
- 画面が View（`setContentView`）のままの Activity では、画面の上に重ねた `ComposeView` にホストを置きます。ダイアログが出ていないときは、タップは下の画面に届きます。画面を作り直す（`setContentView` し直す）ことがあるなら、ホストの `ComposeView` は作り直さないよう、外側の `FrameLayout` に置いたままにしてください。

  ```kotlin
  val frame = FrameLayout(this)
  frame.addView(binding.root)
  frame.addView(ComposeView(this).apply {
      consumeWindowInsets = false     // 下の画面にもインセットを届ける
      setContent { AppTheme { UtComposeDialogHost {} } }
  })
  setContentView(frame)
  ```
- 古いダイアログ（DialogFragment は別ウィンドウ）が出ているときに新しいダイアログを開くと、`OVERLAY` では古いダイアログの下に隠れます。古いダイアログから開く新しいダイアログは、`displayMode = DisplayMode.WINDOW` にしてください（呼び出し元も移したら戻せます）。

移行は、中身の少ないダイアログから順に進めるのがおすすめです。古いダイアログ・メッセージボックス・broker を使う箇所がなくなったら、android-dialog への依存を外し、Activity を `ComponentActivity` に変えられます。

## 3. 書き換えの例

**android-dialog：**

```kotlin
class NameDialog : UtDialogEx() {
    class NameViewModel : UtDialogViewModel() {
        val name = MutableStateFlow("")
    }
    private val viewModel by lazy { getViewModel<NameViewModel>() }

    override fun preCreateBodyView() {
        title = "名前"
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
        widthOption = WidthOption.LIMIT(400)
        heightOption = HeightOption.COMPACT
        gravityOption = GravityOption.CENTER
    }

    override fun createBodyView(savedInstanceState: Bundle?, inflater: IViewInflater): View {
        val controls = DialogNameBinding.inflate(inflater.layoutInflater)
        binder.editTextBinding(controls.name, viewModel.name)
        return controls.root
    }
}

UtImmortalTask.launchTask {
    val vm = createViewModel<NameDialog.NameViewModel>()
    if (showDialog(taskName) { NameDialog() }.status.ok) {
        save(vm.name.value)
    }
}
```

**android-compose-dialog：**

```kotlin
class NameViewModel : UtComposeTaskViewModel() {
    val name = MutableStateFlow("")
}

class NameDialog : UtComposeDialog() {
    init {
        title = "名前"
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
        widthOption = WidthOption.LIMIT(400)
    }

    @Composable
    override fun Content() {
        val vm = viewModel<NameViewModel>()
        val name by vm.name.collectAsState()
        OutlinedTextField(name, { vm.name.value = it }, modifier = Modifier.fillMaxWidth())
    }
}

UtComposeTask.launch("name") {
    val vm = createViewModel<NameViewModel>()
    if (showDialog(NameDialog()).status.ok) {
        save(vm.name.value)
    }
}
```

## 4. API の対応

### タスク

| android-dialog | android-compose-dialog |
|---|---|
| `UtImmortalTask.launchTask { }` | `UtComposeTask.launch(name) { }` |
| `UtImmortalTask.awaitTaskResult { }` | `UtComposeTask.awaitResult(name) { }` |
| `showDialog(taskName) { FooDialog() }` | `showDialog(FooDialog())` |
| `createViewModel<T>()` | `createViewModel<T>()` |
| `getViewModel<T>()`（ダイアログ内） | `viewModel<T>()`（`Content()` 内）、`owner.createViewModel<T>()`（`Content()` の外） |
| `UtDialogViewModel.launchSubTask { }` | `UtComposeTaskViewModel.launchSubTask { }` |
| `UtDialogViewModel.awaitSubTask { }` | `task.awaitSubTask { }`（ViewModel から）、`owner.awaitSubTask { }`（ダイアログから） |
| `UtImmortalTaskManager.application` | `UtComposeTaskManager.application` |

### メッセージボックス

関数の名前と引数は同じです。import を `io.github.toyota32k.compose.dialog.*` に替えてください。違いは次のとおりです。

- ラベルの既定値は null（標準の文字）です。android-dialog の `UtStandardString.OK.text` などを渡していた箇所は、省略できます。
- ラジオ・複数選択の `cancelLabel` の既定値は `""`（標準の「キャンセル」）です。null ならキャンセルボタンなし、は同じです。
- `showThreeChoicesMessageBox` の戻り値は `UtComposeDialog.Status` です。

### ファイル選択・権限

`UtActivityBrokerStore` や `IUtActivityBrokerStoreProvider` は要りません。タスクの中で直接呼びます。

| android-dialog | android-compose-dialog |
|---|---|
| `UtOpenFilePicker().selectFile(mimeTypes)` | `openDocument(*mimeTypes)` |
| `UtOpenMultiFilePicker().selectFiles(mimeTypes)` | `openMultipleDocuments(*mimeTypes)` |
| `UtOpenReadOnlyFilePicker().selectFile(mimeType)` | `getContent(mimeType)` |
| `UtOpenReadOnlyMultiFilePicker().selectFiles(mimeType)` | `getMultipleContents(mimeType)` |
| `UtCreateFilePicker().selectFile(name, mimeType)` | `createDocument(name, mimeType)` |
| `UtDirectoryPicker().selectDirectory(initialPath)` | `openDocumentTree(initialUri)` |
| `UtMediaFilePicker().selectImage()` など | `pickImage()`、`pickVideo()`、`pickVisualMedia(type)` |
| `UtPermissionBroker().requestPermission(p)` | `requestPermission(p)` |
| `UtMultiPermissionsBroker().Request().add(…).execute()` | `requestPermissions { add(…) }` |

android-dialog の picker はインテントを選択画面（chooser）で包んでいましたが、こちらは包みません。

### ダイアログのプロパティ

| android-dialog | android-compose-dialog |
|---|---|
| `title`、`leftButtonType`、`rightButtonType`、オプションボタン、`optionButtonWithAccent` | 同じ（★表示中に変えられる） |
| `leftButton.isEnabled = …` など View への直接の操作 | `leftButtonEnabled` など |
| `noHeader`、`noFooter`、`useCompactCloseButton`、`invisibleBuiltInButton` | 同じ |
| `widthOption`、`heightOption` | 同じ。`HeightOption.CUSTOM` はなし。`FIXED`・`LIMIT` は外枠全体の大きさに効く（android-dialog は中身の領域） |
| `gravityOption`、`customPositionX/Y` | `gravityOption`、`customPosition: DpOffset` |
| `draggable`、`clipVerticalOnDrag`、`clipHorizontalOnDrag` | 同じ |
| `animationEffect` | 同じ |
| `scrollable` | 同じ |
| `bodyContainerMargin`（Int、四辺共通） | `bodyPadding: PaddingValues` |
| `noDialogMargin` | 同じ |
| `guardColor`、`bodyGuardColor`（`GuardColor`） | 同じ（`UtGuardColor`。`DIM`、`THEME_DIM`、`THEME_SEE_THROUGH` などは同名） |
| `bodyGuardView` の表示、`dialogBodyGuardViewVisibility` | `bodyGuardVisible`、`centerProgressVisible`、`BodyGuardContent()` |
| `progressRingOnTitleBar` の表示 | `progressOnTitleBar` |
| `cancellable`、`positiveCancellable` | 同じ |
| `isDialog` | `displayMode = OVERLAY / WINDOW` |
| `adjustContentForKeyboard`、`adjustContentsStrategy` | `keyboardAdjust = NONE / RESIZE / PAN` |
| `systemZoneOption`、`systemZoneFlags` | `windowInsets` |
| `parentVisibilityOption` | 同じ |
| `onKeyDown` のオーバーライド | `onKeyEvent` のオーバーライド |
| `confirmToCompletePositive()` | `suspend` になった。中でメッセージボックスを出して確かめられる |
| `onPositive()`、`onNegative()`、`complete()`、`status` | 同じ |
| `enableFocusManagement()`（UtFocusManager） | なし。Compose 標準のフォーカス移動と `FocusRequester` を使う |

### 全体の設定

| android-dialog（`UtDialogConfig`） | android-compose-dialog（`UtComposeDialogConfig`） |
|---|---|
| `animationEffect`、`fadeInDuration`、`fadeOutDuration`、`draggable` | 同じ |
| `showInDialogModeAsDefault` | `displayMode` |
| `adjustContentForKeyboard`、`adjustContentsStrategy` | `keyboardAdjust` |
| `defaultGuardColor`、`defaultGuardColorOfCancellableDialog`、`defaultBodyGuardColor` | 同じ |
| `dialogMarginOnPortrait`、`dialogMarginOnLandscape`（`Rect`） | 同じ（`PaddingValues`） |
| `dialogTheme`、`dialogFrameId` | `frameShape` など。色はアプリのテーマ（`MaterialTheme`）から取られます |
| `systemZoneOption`、`systemZoneFlags` | ダイアログごとの `windowInsets` |

## 5. なくなったもの

| android-dialog | 理由 |
|---|---|
| `HeightOption.CUSTOM`、`calcCustomContainerHeight()` | 中身の modifier の組み合わせで実現できるため |
| `by bundle.xxx` による値の保存 | ダイアログのオブジェクトが作り直されないため |
| `UtFocusManager` | Compose 標準のフォーカス移動で代替できるため |
| `UtDialogEx` の Binder | `collectAsState()` で代替できるため |
| `UtMortalActivity`、`UtMortalTaskKeeper`、`UtDialogOwnerStack` | ホスト（`UtComposeDialogHost`）に置き換えたため |
| `UtActivityBroker`、`UtActivityBrokerStore` | タスクの拡張関数に置き換えたため |
| `IUtDialogResultReceptor`、`doNotResumeTask` など | DialogFragment や、Activity にメソッドを置いていた頃の仕組みのため |

## 6. 注意すること

- `setContent` の中で、ホストをテーマの内側に置いてください。外枠の色はテーマから取られます。
- ViewModel の値で `bodyGuardVisible` や `rightButtonEnabled` を切り替えるとき、値を `SideEffect { }` の中でだけ読むと、値が変わっても再コンポーズされません。`collectAsState().value` でコンポーズ中に値を取り出してください（[チュートリアル 6 章](./tutorial-ja.md#6-閉じる前に確かめる)）。
- 時間のかかる処理は、ViewModel の `viewModelScope` で動かしてください。`rememberCoroutineScope()` で動かすと、回転したときにキャンセルされます。
