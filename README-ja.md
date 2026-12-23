# android-compose-dialog - Jetpack Compose 用ダイアログライブラリ

<div align="right">
<a href="./README.md">EN</a> | JA
</div>

[![](https://jitpack.io/v/toyota-m2k/android-compose-dialog.svg)](https://jitpack.io/#toyota-m2k/android-compose-dialog)

## このライブラリが解決する課題

「ダイアログを開いてから、ユーザーが答えを決めるまで」は、意味の上ではひと続きの操作です。ところが Android では、その途中で端末を回転したり、別のアプリに切り替えたりするだけで Activity が作り直され、素直に書いたコードでは結果が失われたり、アプリが落ちたりします。

Compose の `if (show) Dialog { … }` は画面の状態としてダイアログを扱うので、「開いて、答えを待って、次に進む」という流れを書くには、状態とコールバックを画面ごとに組み立てることになります。

このライブラリを使うと、次のように書けます。

```kotlin
UtComposeTask.launch("rename") {
    val vm = createViewModel<RenameViewModel>()
    if (showDialog(RenameDialog()).status.ok) {
        repository.rename(vm.name.value)
    }
}
```

`showDialog` はユーザーがダイアログを閉じるまでサスペンドし、途中で回転しても、別のアプリから戻ってきても、正しく結果を返します。

## 特徴

- **ダイアログを suspend 関数で表示し、結果を受け取る。** メッセージボックス（`showYesNoMessageBox` など）、選択ボックス、ファイル選択（`openDocument` など）、権限の要求（`requestPermission`）も同じように書けます。
- **Activity の作り直しの影響を受けない。** ダイアログの中身の状態は、タスクの ViewModel と `rememberSaveable` に保たれます。
- **画面の外からも表示できる。** 通信処理や認証処理などから、そのとき前面にある Activity にダイアログを出せます。
- **`ComponentActivity` ならよい。** 特別な基底クラスも Fragment も要りません。`setContent` の中に `UtComposeDialogHost { }` を置くだけです。
- **外枠の共通化。** タイトル、ボタン、大きさ、位置、ドラッグ、処理中の表示などは共通の外枠が受け持ち、ダイアログごとには中身（`@Composable fun Content()`）だけを書きます。アプリのダイアログの見た目が自然に揃います。
- **子ダイアログ。** ダイアログの中から、確認のメッセージボックスや別のダイアログを開き、その結果を待てます。

View ベースのアプリには、前身の [android-dialog](https://github.com/toyota-m2k/android-dialog)（DialogFragment ベース）を引き続き使えます。2 つのライブラリは同じアプリの中で共存できます。

## インストール

settings.gradle.kts に、maven リポジトリ https://jitpack.io を加えます。

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

モジュールの build.gradle.kts に依存関係を加えます。Tag には [リリース](https://github.com/toyota-m2k/android-compose-dialog/releases) のバージョン（例：`0.1.0`）を指定します。

```kotlin
dependencies {
    implementation("com.github.toyota-m2k:android-compose-dialog:Tag")
}
```

必要な環境：minSdk 26 以上、Jetpack Compose（Material 3）。

## 使い方の概要

### 1. ホストを置く

Activity の `setContent` で、画面全体を `UtComposeDialogHost` で包みます。

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                UtComposeDialogHost {
                    MainScreen()
                }
            }
        }
    }
}
```

### 2. ダイアログを作る

`UtComposeDialog` を継承し、`init` で外枠を設定し、`Content()` に中身を書きます。

```kotlin
class RenameViewModel : UtComposeTaskViewModel() {
    val name = MutableStateFlow("")
}

class RenameDialog : UtComposeDialog() {
    init {
        title = "名前の変更"
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
        widthOption = WidthOption.LIMIT(400)
    }

    @Composable
    override fun Content() {
        val vm = viewModel<RenameViewModel>()   // タスクで作った ViewModel が返る
        val name by vm.name.collectAsState()
        OutlinedTextField(name, { vm.name.value = it }, modifier = Modifier.fillMaxWidth())
    }
}
```

### 3. タスクから表示する

```kotlin
Button(onClick = {
    UtComposeTask.launch("rename") {
        val vm = createViewModel<RenameViewModel>()
        if (showDialog(RenameDialog()).status.ok) {
            // vm.name.value を使う
        }
    }
}) { Text("名前を変更") }
```

## ドキュメント

| ドキュメント | 内容 |
|---|---|
| [チュートリアル](./doc/tutorial-ja.md) | ホストの置き方から、ダイアログ、ViewModel、確認、子ダイアログ、処理中の表示、メッセージボックス、ファイル選択までを順に説明します |
| [リファレンス](./doc/reference-ja.md) | タスク、ホスト、ダイアログのプロパティ、全体の設定、メッセージボックス、ActivityResult の関数の一覧 |
| [android-dialog からの移行](./doc/migration-ja.md) | android-dialog（UtDialog）との対応と、移行の進め方 |

## サンプル

[sample モジュール](./sample) に、主な機能を使った例があります。

## ライセンス

Apache License 2.0
