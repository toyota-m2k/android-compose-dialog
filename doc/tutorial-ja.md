# チュートリアル

<div align="right">
<a href="./tutorial.md">EN</a> | JA
</div>

ホストの置き方から順に、ダイアログを作って使うまでを説明します。コードは [sample モジュール](../sample) の例をもとにしています。

## 1. 仕組み

このライブラリは、2 つの寿命を分けて扱います。

- **Activity**：回転や、別のアプリへの切り替えで、破棄されたり作り直されたりする。
- **タスク（`UtComposeTask`）**：ダイアログを開いてから、ユーザーが答えを決めるまでの操作。Activity が作り直されても続く。

ダイアログのオブジェクトと、ダイアログが使う ViewModel はタスクの側にあります。Activity の側の `UtComposeDialogHost` は、タスクから頼まれたダイアログを描くだけです。Activity が作り直されると、新しい Activity のホストが同じダイアログを描き直します。

## 2. ホストを置く

ダイアログを表示する Activity の `setContent` で、画面全体を `UtComposeDialogHost` で包みます。Activity は `ComponentActivity` の派生であれば何でも構いません。

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface {
                    UtComposeDialogHost {
                        MainScreen()
                    }
                }
            }
        }
    }
}
```

- ホストはテーマ（`MaterialTheme`）の内側に置きます。ダイアログの外枠の色は、テーマから取られます。
- ホストは、画面が前面に来る（RESUMED になる）たびに「前面のホスト」として登録されます。タスクからのダイアログは、前面のホストが描きます。Activity を 2 つ重ねて開いた場合、ダイアログは前面の Activity に表示されます。

## 3. 最初のダイアログ

`UtComposeDialog` を継承し、`init` で外枠（タイトル、ボタンなど）を設定し、`Content()` に中身を書きます。

```kotlin
class MessageDialog(private val message: String) : UtComposeDialog() {
    init {
        title = "Message"
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() {
        Text(message)
    }
}
```

外枠は次の構成です。ヘッダ、フッタ、ボタンの描画は外枠が受け持つので、ダイアログごとに書くのは中身だけです。

```
┌──────────────────────────────────┐
│ タイトル                       × │ ← ヘッダ
├──────────────────────────────────┤
│ Content()                        │
├──────────────────────────────────┤
│ [オプション]      [左ボタン][右ボタン] │ ← フッタ
└──────────────────────────────────┘
```

## 4. タスクから表示して、結果を受け取る

ダイアログは、タスクの中で `showDialog()` を呼んで表示します。`showDialog()` は、ダイアログが閉じられるまでサスペンドし、閉じたダイアログを返します。結果は `status` で分かります。

```kotlin
Button(onClick = {
    UtComposeTask.launch("message") {
        val dlg = showDialog(MessageDialog("こんにちは"))
        if (dlg.status.ok) { /* ... */ }
    }
}) { Text("表示") }
```

- `UtComposeTask.launch(name) { }` はタスクを始め、すぐに戻ります。どのスレッドから呼んでも構いません。
- 同じ名前のタスクが実行中のときは、何もしません（ボタンの連打で、同じダイアログが重ならないようにするため）。終わるのを待って始めたいときは `allowSequential = true` を指定します。
- タスクの結果を呼び出した側で受け取りたいときは、`UtComposeTask.awaitResult(name) { … }` を使います。ブロックの戻り値が返ります。

`status` は次のどれかです。

| status | 閉じ方 |
|---|---|
| `POSITIVE` | positive のボタン（OK、はい、完了など） |
| `NEGATIVE` | negative のボタン（キャンセル、いいえなど）、閉じるボタン（×）、背景のタップ、戻るキー |
| `NEUTRAL` | オプションボタン（既定の動作のとき） |

`status.ok`、`status.yes`、`status.cancel` などの別名もあります。

## 5. ViewModel でデータをやり取りする

ダイアログに入力されたデータは、ViewModel に持たせます。ViewModel は、タスクの側で `createViewModel()` を使って作ります。ダイアログの `Content()` の中では、標準の `viewModel()` で同じ ViewModel を取り出せます。ViewModel はタスクに結び付いているので、Activity が作り直されても残り、タスクが終わると破棄されます。

```kotlin
class InputViewModel : UtComposeTaskViewModel() {
    val text = MutableStateFlow("")
}

class InputDialog : UtComposeDialog() {
    init {
        title = "入力"
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
        widthOption = WidthOption.LIMIT(480)
    }

    @Composable
    override fun Content() {
        val vm = viewModel<InputViewModel>()
        val text by vm.text.collectAsState()
        OutlinedTextField(text, { vm.text.value = it }, modifier = Modifier.fillMaxWidth())
    }
}

fun showInput() {
    UtComposeTask.launch("input") {
        val vm = createViewModel<InputViewModel>().apply { text.value = "初期値" }
        if (showDialog(InputDialog()).status.ok) {
            save(vm.text.value)
        }
    }
}
```

- ViewModel は `UtComposeTaskViewModel` を継承すると、ViewModel から子ダイアログを開けます（7 章）。普通の `ViewModel` でも使えます。
- ちょっとした状態は、`Content()` の中で `rememberSaveable` に持たせても構いません。回転しても残ります。
- ダイアログのオブジェクト自体も、Activity が作り直されても同じものが使われます。設定値は普通のプロパティに持たせて構いません。

## 6. 閉じる前に確かめる

ボタンが押されたとき、閉じてよいかを確かめるには、`confirmToCompletePositive()`（または `confirmToCompleteNegative()`）をオーバーライドします。false を返すと、ダイアログは閉じません。suspend 関数なので、確認のためにメッセージボックスを出すこともできます。

```kotlin
override suspend fun confirmToCompletePositive(): Boolean {
    val vm = owner.createViewModel<InputViewModel>()
    if (vm.text.value.isNotBlank()) return true
    owner.awaitSubTask { showConfirmMessageBox(null, "何か入力してください。") }
    return false
}
```

`owner` は、このダイアログを表示しているタスクです。

ボタンの有効・無効は、表示中に変えられます（`leftButtonEnabled`、`rightButtonEnabled`、`optionButtonEnabled`）。

```kotlin
@Composable
override fun Content() {
    val vm = viewModel<InputViewModel>()
    val text = vm.text.collectAsState().value
    OutlinedTextField(text, { vm.text.value = it })
    SideEffect { rightButtonEnabled = text.isNotBlank() }
}
```

> **注意：** `SideEffect { }` の中でだけ読んだ値は、変わっても再コンポーズのきっかけになりません。`by` で受けた値は、使った場所で読まれるからです。上の例のように、`collectAsState().value` でコンポーズ中に値を取り出しておくか、その値をコンポーズ中にも使ってください。

## 7. 子ダイアログ

ダイアログの中から、別のダイアログやメッセージボックスを開くことができます。

**ViewModel から開く：** `UtComposeTaskViewModel.launchSubTask { }` を使います。サブタスクは親のタスクの子として動き、親のタスクがキャンセルされると一緒に終わります。

```kotlin
class InputViewModel : UtComposeTaskViewModel() {
    fun showHelp() {
        launchSubTask {
            showConfirmMessageBox("ヘルプ", "名前を入力してください。")
        }
    }
}
```

**結果を待つ：** `confirmToCompletePositive()` の中など、タスクのコルーチンから結果を待つときは `owner.awaitSubTask { }` を使います（6 章の例）。

**親の表示：** 子ダイアログを開いている間、既定では親のダイアログは隠れ、子を閉じると再び表示されます。子の `parentVisibilityOption` で変えられます。

| parentVisibilityOption | 動き |
|---|---|
| `HIDE_AND_SHOW`（既定） | 開くときに親を隠し、閉じたら再表示する |
| `NONE` | 親も表示したまま |
| `HIDE_AND_SHOW_ON_NEGATIVE` | NEGATIVE で閉じたときだけ再表示する（「破棄しますか？」→「いいえ」で親に戻る、など） |
| `HIDE_AND_SHOW_ON_POSITIVE` | POSITIVE で閉じたときだけ再表示する |
| `HIDE_AND_LEAVE_IT` | 再表示しない |

## 8. 大きさと位置

| プロパティ | 値 |
|---|---|
| `widthOption` | `COMPACT`（中身に合わせる。既定）、`FULL`（画面いっぱい）、`FIXED(dp)`、`LIMIT(dp)`（画面いっぱいまで広げるが、dp を超えない） |
| `heightOption` | `COMPACT`（既定）、`FULL`、`FIXED(dp)`、`LIMIT(dp)`、`AUTO_SCROLL`（中身に合わせ、収まらなければスクロール） |
| `gravityOption` | `CENTER`（既定）、`RIGHT_TOP`、`LEFT_TOP`、`CUSTOM`（`customPosition` の位置） |
| `draggable` | true ならヘッダのドラッグで動かせる |

中身が長くなるときは、`heightOption = HeightOption.AUTO_SCROLL` にするか、`scrollable = true` にすると、外枠が中身をスクロールで包みます。中身が `LazyColumn` など自分でスクロールするものなら、`scrollable` は false のままにして、`heightOption` を `FULL` や `LIMIT` にします。

## 9. 処理中の表示

通信中などに中身を操作できなくするには、`bodyGuardVisible` を true にします。中身が半透明の覆いで隠れ、操作できなくなります（ヘッダとフッタは覆いません）。`centerProgressVisible` で覆いの中央に、`progressOnTitleBar` でタイトルの右に、進捗リングを出せます。

```kotlin
@Composable
override fun Content() {
    val vm = viewModel<UploadViewModel>()
    val busy = vm.busy.collectAsState().value
    SideEffect {
        bodyGuardVisible = busy
        centerProgressVisible = busy
        rightButtonEnabled = !busy
    }
    // ...
}
```

覆いの上に、進み具合などを詳しく出したいときは、`BodyGuardContent()` をオーバーライドします。

```kotlin
@Composable
override fun BoxScope.BodyGuardContent() {
    val progress = viewModel<UploadViewModel>().progress.collectAsState().value
    CircularProgressIndicator(Modifier.align(Alignment.Center))
    Text("$progress %", Modifier.align(Alignment.BottomCenter))
}
```

時間のかかる処理は、ViewModel の `viewModelScope` で動かしてください。ダイアログの `rememberCoroutineScope()` で動かすと、回転したときに処理がキャンセルされます。

## 10. メッセージボックスと選択ボックス

確認や簡単な選択には、ダイアログを作らずに、用意されている関数を使えます。どれもタスクの中で呼び、ユーザーが閉じるまでサスペンドします。

```kotlin
UtComposeTask.launch("delete") {
    if (showYesNoMessageBox("削除", "このファイルを削除しますか？")) {
        delete()
        showConfirmMessageBox(null, "削除しました。")
    }
}
```

| 関数 | 戻り値 |
|---|---|
| `showConfirmMessageBox(title, message)` | なし（OK だけ） |
| `showOkCancelMessageBox(title, message)` | OK なら true |
| `showYesNoMessageBox(title, message)` | はいなら true |
| `showThreeChoicesMessageBox(title, message, positive, neutral, negative)` | `Status` |
| `showSingleSelectionBox(title, items)` | 選んだ位置（キャンセルは -1） |
| `showRadioSelectionBox(title, items, initialSelection)` | 選んだ位置（キャンセルは -1） |
| `showMultiSelectionBox(title, items, initialSelections)` | 選択状態の配列（キャンセルは空の配列） |

title や message に文字列リソースの ID を渡すオーバーロードもあります。

## 11. ファイルの選択と権限の要求

ファイルの選択や権限の要求も、タスクの中から suspend 関数で呼べます。結果を待っている間に Activity が作り直されても、結果はタスクに届きます。

```kotlin
UtComposeTask.launch("export") {
    val uri = createDocument("photo.jpg", "image/jpeg") ?: return@launch
    save(uri)
}

UtComposeTask.launch("scan") {
    if (!requestPermission(Manifest.permission.CAMERA)) {
        showConfirmMessageBox(null, "カメラを使えません。")
        return@launch
    }
    // ...
}
```

使える関数は [リファレンス](./reference-ja.md#activityresult) を見てください。任意の `ActivityResultContract` を使うときは `launchForResult(contract, input)` を使います。

## 12. 画面の外から表示する

タスクはどこからでも始められます。通信処理や認証処理の途中で、ユーザーに入力を求めることもできます。ダイアログは、そのとき前面にある Activity に表示されます。

```kotlin
suspend fun askPassword(): String? =
    UtComposeTask.awaitResult("password") {
        val vm = createViewModel<PasswordViewModel>()
        if (showDialog(PasswordDialog()).status.ok) vm.password.value else null
    }
```

特定の Activity に表示したいときは `showDialogOn<MainActivity>(dialog)` を使います。その Activity が前面に来るまで待ってから表示します。

## 13. 全体の設定

ダイアログ全体の既定値は、アプリの起動時に `UtComposeDialogConfig` で設定します。

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        UtComposeDialogConfig.draggable = true
        UtComposeDialogConfig.defaultGuardColorOfCancellableDialog = UtGuardColor.SCRIM
    }
}
```

設定できる項目は [リファレンス](./reference-ja.md#utcomposedialogconfig) を見てください。
