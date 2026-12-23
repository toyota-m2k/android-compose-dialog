# android-compose-dialog 実装計画

作成：2026-12-23

## 1. 目的と前提

- **目的:** Compose で書いたアプリのためのダイアログライブラリを、新しく作る。最初の利用先は boodroid の Compose 化。
- **android-dialog から受け継ぐ考え方:**
  - ユーザーの操作を `suspend` 関数として書く（`val r = showDialog(...)`）。
  - ダイアログを、Activity の作り直し（回転など）の影響を受けない「タスク」に結び付ける。
  - 画面の外（例：boodroid の認証処理）から、いま前面にある Activity にダイアログを出せる。
  - 外枠を共通にし、ダイアログごとには中身だけを書いて、アプリ全体のデザインを揃える。
- **android-dialog から受け継がないもの:**
  - `UtMortalActivity` などの基底 Activity。AppCompat と Fragment への依存。
  - DialogFragment と、作り直しに備えた bundle での値の保存。
  - Activity にメソッドを置いていた頃の名残（`IUtDialogResultReceptor` など）。
  - View・android-binding・android-viewex との連携。
- **android-dialog の扱い:** View アプリのためのライブラリとして、そのまま残す。

## 2. 方式の概要

```
 ┌──────────── タスク（Activity の作り直しの影響を受けない）──────────────────────┐
 │  UtComposeTask.launch("offline") {                                           │
 │      createViewModel<OfflineViewModel>()                                     │
 │      val r = showDialog(OfflineDialog())     ← 表示要求を登録して結果を待つ    │
 │      val uri = selectFile("image/jpeg")      ← ファイルピッカーも同じ形で待つ   │
 │  }                                                                           │
 └──────────────────────────────┬───────────────────────────────────────────────┘
                                │ 表示要求・ActivityResult 要求
                                ▼
                 UtComposeTaskManager（プロセス全体で 1 つ）
                 ・ホストの一覧（RESUMED のものが「前面」）
                 ・表示要求の一覧（StateFlow）
                                │
                                ▼
 ┌────────── 任意の ComponentActivity ──────────────┐
 │  setContent {                                     │
 │      AppTheme { Box {                             │
 │          MainScreen()                             │
 │          UtComposeDialogHost()   ← 自分を登録し、 │
 │      } }                           要求を描く     │
 │  }                                                │
 └───────────────────────────────────────────────────┘
```

### 2.1 前面の Activity を知る

- `UtComposeDialogHost` は、置かれた画面の Lifecycle が RESUMED になったら自分を `UtComposeTaskManager` に登録し、PAUSED になったら外す。
- 「前面のホスト」は、最後に RESUMED になったホストとする。
- Activity の基底クラスは問わない。`setContent` を使う `ComponentActivity` ならどれでもよい。
- ダイアログを出せる場所は「ホストが置かれている画面」と同じ意味になる。ホストのない画面では出せないが、ホストが前面に来るまで待つ（今の android-dialog と同じ動き）。
- 表示先は 3 通りで指定できるようにする。
  - 前面のホスト（既定）
  - Activity のクラスを指定
  - 条件を渡して選ぶ

### 2.2 タスク

- `UtComposeTask.launch(name) { … }` で始める。プロセス全体で使う CoroutineScope の上で動くので、Activity の作り直しの影響を受けない。
- android-dialog の UtImmortalTask から次の機能を受け継ぐ。
  - タスク名
  - 同名タスクの扱い（実行中なら断る／順番待ちにする）
  - サブタスク（ダイアログの中から別のダイアログやメッセージボックスを開く）
  - 結果を返す形（`awaitResult`）
- タスクごとに ViewModel の置き場所（ViewModelStore）を持つ。タスクが終わったら片付ける。

### 2.3 ダイアログの表示

- `showDialog(dialog)` は、ダイアログのオブジェクトを表示要求として登録し、閉じられるまで待つ（`CompletableDeferred`）。
- 表示要求はメモリ上のタスク側にあるので、Activity が作り直されても失われない。新しい Activity のホストが同じ要求を描き直す。
- ダイアログのオブジェクトは作り直されないので、設定値は普通のプロパティでよい（bundle に保存しない）。
- 中身の `rememberSaveable` は、ホスト内の `SaveableStateHolder` で要求ごとに保存・復元する。
- タスクがキャンセルされたら、表示要求を取り除く。

### 2.4 ViewModel とダイアログの結び付け

- タスクの中で `createViewModel<T>()` を呼んで作り、ダイアログの `Content()` の中で `viewModel<T>()` で取り出す。
- `viewModel<T>()` は、ダイアログが属するタスクの ViewModelStore から取り出す。Compose 標準の `viewModel()`（Activity の ViewModelStore を使う）とは別物なので、名前の付け方はフェーズ 0 で決める。

### 2.5 ファイルピッカーと権限要求

- ホストの中で `rememberLauncherForActivityResult` を使い、ActivityResult を `suspend` で待てるようにする。
  - ファイルを開く・作る
  - フォルダを選ぶ
  - メディアを選ぶ
  - 権限を要求する
- 待っている間に Activity が作り直されても、結果は新しい Activity のホストに届く。このため、要求と結果をホスト経由でタスクに返す仕組みにする。`rememberLauncherForActivityResult` 自体が作り直しを越えて結果を受け取れる。
- android-dialog の broker のように、Activity に登録する必要はない。

## 3. リポジトリとモジュールの構成

| モジュール | 内容 |
|---|---|
| `:compose-dialog`（ライブラリ） | タスク、ホスト、外枠、ダイアログの基底クラス、メッセージボックス、ActivityResult 連携 |
| `:sample`（アプリ） | 使い方の例。各オプションを試せる画面 |

- **パッケージ:** `io.github.toyota32k.compose.dialog`（仮）
- **公開する座標:** `com.github.toyota-m2k:android-compose-dialog:<tag>`（JitPack）と GitHub Packages。android-dialog と同じ流れで公開する。
- **依存:**
  - Compose BOM、Material3
  - `androidx.activity:activity-compose`
  - `androidx.lifecycle`（runtime-compose、viewmodel）
  - android-utilities（ログなど）
  - android-dialog・appcompat・fragment には依存しない
- **ビルド設定:** android-media-player の `libPlayerCompose` に合わせる。
  - AGP 9.5.3
  - Compose プラグイン 2.2.10
  - BOM 2026.12.00
  - compileSdk 37.1
  - minSdk 26
  - JDK 17

## 4. API の形（案）

```kotlin
class OfflineDialog : UtComposeDialog() {
    init {
        title = "オフライン"
        widthOption = WidthOption.LIMIT(400)
        heightOption = HeightOption.AUTO_SCROLL
        draggable = true
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
    }

    @Composable
    override fun Content() {
        val vm = taskViewModel<OfflineViewModel>()
        val items by vm.items.collectAsState()
        // 中身だけを書く
    }

    override suspend fun confirmToCompletePositive(): Boolean =
        taskViewModel<OfflineViewModel>().validate()
}

// 呼び出し側
UtComposeTask.launch("offline") {
    createViewModel<OfflineViewModel>()
    if (showDialog(OfflineDialog()).status.ok) { … }
    if (showYesNoMessageBox(null, "削除しますか？")) { … }
}
```

- **外枠:** `@Composable fun UtDialogFrame(dialog, content)`。android-dialog の `dialog_frame` と同じ構成にする。
  - ヘッダ：タイトル、タイトルバーの進捗表示、左右のボタン、閉じるボタン
  - 中身
  - フッタ：ボタン
  - 中身を覆う重ね表示と、中央の進捗表示

  ヘッダとフッタは、ダイアログ側で Composable を渡して差し替えられるようにする。
- **全体の既定値:** `UtComposeDialogConfig` に置く。
  - 色・形・文字の定義
  - 余白
  - アニメーションの有無、ドラッグの可否などの既定値
- **テーマ:** 外枠の色は、既定では `MaterialTheme` から取る。アプリのテーマの中にホストを置けば、外枠と中身の見た目が揃う。
- **名前:** android-dialog の名前と区別できるようにする。移行中の boodroid には両方が入るので、import が紛らわしくならないようにするため。上の名前は仮で、フェーズ 0 で確定する。

## 5. プロパティの整理（android-dialog の UtDialog との対応）

「Compose 版」は新しいライブラリでの名前と型。プロパティは `init` か呼び出し側で設定する。
State（★）と書いたものは、表示中に変えると画面に反映される。
括弧内の数字は、boodroid でそのプロパティを使っている箇所の数。

### 5.1 そのまま残す

| UtDialog のプロパティ | Compose 版 | 内部での実現方法 |
|---|---|---|
| `title` | `title` ★ | 外枠のヘッダ |
| `leftButtonType` / `rightButtonType` / オプションボタン、`optionButtonWithAccent` | 同じ ★ | 外枠のヘッダとフッタ |
| `noHeader`(2) / `noFooter`(2) / `useCompactCloseButton`(1) / `invisibleBuiltInButton` | 同じ | 外枠の組み立て |
| `widthOption` / `heightOption`(12)：COMPACT / FULL / FIXED / LIMIT / AUTO_SCROLL | 同じ | `wrapContentSize`、`fillMaxWidth`、`width(hint)`、`widthIn(max=…)`、`heightIn(max=…)` と `verticalScroll` |
| `gravityOption`(8)、`customPositionX/Y` | 同じ | `Alignment` と `offset` |
| `draggable`(6)、`clipVerticalOnDrag` / `clipHorizontalOnDrag` | 同じ | `pointerInput` と `offset`、画面内に収める補正。位置はダイアログのオブジェクトに持つ |
| `animationEffect` | 同じ | `AnimatedVisibility`（フェード） |
| `noDialogMargin` | 同じ | 外側の `padding` |
| `guardColor`(3) / `bodyGuardColor`(1) | 同じ（型は `Color`） | 背景の `Box` と、中身を覆う重ね表示 |
| `cancellable`(4) ★ / `positiveCancellable` | 同じ | 背景のタップ、戻るボタン（`BackHandler`） |
| `scrollable`(2) | 同じ | 外枠が中身を `verticalScroll` で包む。中身が `LazyColumn` のときは false にする |
| `parentVisibilityOption` | 同じ | ホストが親の要求を隠す（描かない、または透明にする） |
| `status` / `complete()` / `onPositive()` / `onNegative()` | 同じ | 結果を待っている側に返す |
| `confirmToCompletePositive()` | `suspend` に変える | 確認のためにサブダイアログを出せるようにする |
| 進捗表示（タイトルバー・中央） | 同じ ★ | 外枠の重ね表示 |

### 5.2 形を変えて残す

| UtDialog のプロパティ | Compose 版 | 変える理由 |
|---|---|---|
| `bodyContainerMargin`(1)（`Int`、四辺共通） | `bodyPadding: PaddingValues` | 今は `onViewCreated()` で View を直接触っていた、四辺を別々に指定する用途を、プロパティで指定できるようにする |
| `isDialog`（ダイアログモードかフラグメントモードか） | `displayMode = OVERLAY`（既定）/ `WINDOW` | OVERLAY は Activity の画面の上に重ねて描く（フラグメントモードに当たる）。WINDOW は Compose の `Dialog`（別ウィンドウ）で描く（ダイアログモードに当たる） |
| `systemZoneOption`(1) / `systemZoneFlags` | `windowInsets: WindowInsets`（既定 `safeDrawing`） | Compose の `WindowInsets` で直接指定する |
| `adjustContentForKeyboard` + `adjustContentsStrategy` | `keyboardAdjust = NONE / PAN / RESIZE` | RESIZE は `imePadding()`。PAN はフォーカスのある入力欄を見える位置まで動かす。検出方式の選択（`BY_WINDOW_INSETS` / `BY_GLOBAL_LAYOUT`）は、Compose の WindowInsets で足りるはずなので外す（フェーズ 0 で確認） |
| `onKeyDown` のオーバーライド(2) | `onKeyEvent(event): Boolean` をオーバーライド | 外枠が `Modifier.onKeyEvent` で呼ぶ |
| `leftButton`(2) / `rightButton`(3) など外枠の View への直接参照 | ボタンの `enabled` などを State で持つ。ヘッダとフッタを差し替えるスロットを新設 | View への参照はなくなるため、直接書き換えていた処理をプロパティやスロットに置き換える |
| `UtDialogConfig` の View テーマ・スタイル | `UtComposeDialogConfig` の色・形・文字 | View のテーマは Compose には効かない |

### 5.3 なくすもの

| UtDialog のプロパティ・仕組み | 理由 |
|---|---|
| `HeightOption.CUSTOM`（`calcCustomContainerHeight()`） | 中身の modifier の組み合わせで実現できるため（了承済み） |
| `by bundle.xxx` による値の保存 | ダイアログのオブジェクトが作り直されないため不要 |
| `enableFocusManagement()`(1) / UtFocusManager | Compose 標準のフォーカス移動（Tab・矢印キー）と `FocusRequester` で代替する |
| `createBodyView()` / `preCreateBodyView()` | `Content()` と `init` に置き換える |
| `UtDialogEx` の Binder（android-binding 連携） | Compose では StateFlow を `collectAsState()` で読むため不要 |
| `doNotResumeTask`、`IUtDialogResultReceptor` など | DialogFragment や、Activity にメソッドを置いていた頃の仕組みのため不要 |
| `UtMortalActivity` / `UtMortalTaskKeeper` / `UtDialogOwnerStack` | ホストによる登録（2.1）に置き換える |
| `UtActivityBroker` / `UtActivityBrokerStore` | ホスト内の `rememberLauncherForActivityResult`（2.5）に置き換える |

## 6. フェーズ

### フェーズ 0：試作（技術的な不安を先に確かめる）

プロジェクトの雛形（Gradle、`:compose-dialog`、`:sample`、JitPack 用の設定）を作り、最小限のタスク・ホスト・外枠で次を端末で確かめる。

1. タスクから表示し、結果を待てる。
2. 回転しても消えず、中身の `rememberSaveable` も残る。
3. 画面の外（Service や通信処理から `launch`）から、前面の Activity に出せる。Activity を 2 つ重ねたとき、前面のほうに出る。
4. OVERLAY と WINDOW の両方で、`imePadding()` がキーボードに合わせて動く。
5. ドラッグで動かせ、画面内に収まる。回転しても位置が保たれる。
6. ファイルピッカーを開いている間に回転しても、結果がタスクに返る。

あわせて、クラスや関数の名前を確定する。

### フェーズ 1：タスクとホスト

- `UtComposeTaskManager`、`UtComposeTask`。名前、同名タスクの扱い、サブタスク、結果を返す形。
- タスクごとの ViewModelStore、`createViewModel` / `taskViewModel`。
- ホストの登録と前面の判定、表示先の 3 通りの指定。
- 表示要求の登録と描画、`SaveableStateHolder`、キャンセル時の後始末。
- 単体テスト：タスクの管理、前面の判定、表示要求の管理。

### フェーズ 2：外枠と基本のダイアログ

- 外枠：タイトル、ボタン、ヘッダ・フッタなし、閉じるボタン。
- 結果の返し方：`complete()`、`confirmToCompletePositive()`、背景のタップ、戻るボタン。
- サブダイアログと `parentVisibilityOption`。

### フェーズ 3：メッセージボックスと選択ボックス

- 確認、OK/キャンセル、はい/いいえ、3 択の各メッセージボックス。
- 単一選択、ラジオボタン、複数選択の各選択ボックス。
- boodroid で、親ダイアログから子のメッセージボックスを開く流れを移せるよう、ダイアログの移行より前に用意する。

### フェーズ 4：表示オプション

- `widthOption` / `heightOption` / `gravityOption`。
- `draggable` と画面内に収める補正。
- `animationEffect`。
- `guardColor` / `bodyGuardColor`、進捗表示。
- `bodyPadding`、`noDialogMargin`、`windowInsets`、`keyboardAdjust`。
- `onKeyEvent`、ヘッダ・フッタのスロット。
- `UtComposeDialogConfig`。

### フェーズ 5：ActivityResult 連携

- ファイルを開く・作る、フォルダを選ぶ、メディアを選ぶ、権限を要求する。

### フェーズ 6：最初のリリースと boodroid の移行

- README（英語と日本語）、`doc/` の説明を書き、0.1.0 としてリリースする。
- boodroid の移行は中身の少ないものから順に進める。

  1. `QRCodeDialog`、`OfflineDialog`
  2. `PasswordDialog`（画面の外から出す例）、`RatingDialog`
  3. `HostAddressDialog`、`HostSettingsDialog`、`PreferencesDialog`、`SaveImageDialog`
  4. `VideoSelectDialog`、`WhatsNewDialog`、`WallpaperDialog`

  ダイアログを移すときは、その呼び出し側の `launchTask` も新しい API に書き換える。新旧のタスクは互いのダイアログを呼べないため。

- 移行中、MainActivity は `UtMortalActivity` を継承したまま、新しいホストも置く。2 つの仕組みは互いに干渉しない。
- 古いダイアログ・メッセージボックス・broker がなくなったら、boodroid から android-dialog への依存を外す。あわせて、Activity を `ComponentActivity` に変える。

## 7. リスクと未決事項

| 項目 | 内容 | 対応 |
|---|---|---|
| キーボードの扱い | WINDOW（別ウィンドウ）で `imePadding()` が効かない場合がある。android-dialog が `BY_GLOBAL_LAYOUT` を用意していたのはこのため | フェーズ 0 で確認する。効かなければ、WINDOW のときだけ回避策を入れるか、OVERLAY を既定にして WINDOW を例外扱いにする |
| ActivityResult の結果の届け先 | 要求中に Activity が作り直されたとき、結果を受け取るのは新しい Activity のホスト | フェーズ 0 で確認する。`rememberLauncherForActivityResult` のキーを要求ごとに固定する |
| 名前の重複 | 移行中の boodroid には android-dialog と両方が入る | 名前を android-dialog と区別できるものにする（フェーズ 0 で確定） |
| 2 つの外枠の見た目 | 移行中は View の外枠と Compose の外枠が混在する | 色・余白・文字の大きさの既定値を android-dialog に合わせる |
| プロセス終了後の復元 | ダイアログは復元されない | android-dialog でも待っていたタスクは失われるため、実質的な違いはない。対応しない |
