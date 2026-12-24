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
 │      AppTheme {                                   │
 │          UtComposeDialogHost {   ← 自分を登録し、 │
 │              MainScreen()          要求を画面の   │
 │          }                         上に重ねて描く │
 │      }                                            │
 │  }                                                │
 └───────────────────────────────────────────────────┘
```

### 2.1 前面の Activity を知る

- `UtComposeDialogHost` は、置かれた画面の Lifecycle が RESUMED になるたびに自分を `UtComposeTaskManager` の先頭（前面）に移し、画面が破棄されたら外す。
  - PAUSED では外さない。ファイルピッカーなど別アプリの画面が上にある間も、戻ってきたときに同じホストが描き続けられるようにするため（フェーズ 0 で決定）。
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
- ホストはダイアログを描くとき、`LocalViewModelStoreOwner` をタスクにする。このため、ダイアログの中では Compose 標準の `viewModel<T>()` が、そのままタスクの ViewModel を返す。専用の関数（`taskViewModel` など）は作らない（フェーズ 0 で決定）。
  - ダイアログの中から Activity の ViewModel を使いたい場合は、呼び出し側で引数として渡す。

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
        val vm = viewModel<OfflineViewModel>()
        val items by vm.items.collectAsState()
        // 中身だけを書く
    }

    override suspend fun confirmToCompletePositive(): Boolean =
        viewModel<OfflineViewModel>().validate()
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
- タスクごとの ViewModelStore、`createViewModel`、ダイアログの中の `viewModel()`。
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

## 8. フェーズ 0 の結果（2026-12-23）

### 8.1 作ったもの

- **Gradle の雛形:** android-media-player の `libPlayerCompose` と同じビルド設定にした。
  - ルート：`settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、Gradle 9.9.4 の wrapper
  - 公開用：`jitpack.yml`（JDK 21）、`.github/workflows/gradle-publish.yml`（GitHub Packages）
  - `:compose-dialog`（`io.github.toyota32k.compose.dialog`、成果物名 `android-compose-dialog`）と `:sample`
  - 依存は Compose BOM、Material3、activity-compose、lifecycle（runtime-compose、viewmodel-compose）、android-logger だけ。android-utilities は今のところ不要だったので入れていない。
- **`:compose-dialog` の試作（最小限）:**

  | ファイル | 内容 |
  |---|---|
  | `UtComposeTaskManager` | タスクの起動（同名タスクの扱い）、ホストの一覧、表示要求の一覧 |
  | `HostStack` | 前面のホストの判定（Android に依存しない。単体テスト 4 件） |
  | `UtComposeTask` | `launch`、`createViewModel`、`showDialog`、`showDialogOn<A>`、`launchForResult`、`openDocument` |
  | `UtRequest` | 表示要求（ダイアログ、ActivityResult） |
  | `UtComposeDialog` | ダイアログの基底クラス（タイトル、左右のボタン、`cancellable`、`displayMode`、`draggable`、結果） |
  | `UtDialogFrame` | 背景・配置（ドラッグと画面内への補正）・外枠 |
  | `UtComposeDialogHost` | ホスト。画面を包む形（`UtComposeDialogHost { MainScreen() }`） |

- **`:sample`:** 6 項目を試すボタンを置いた画面を、MainActivity と SubActivity の両方に用意した。どちらも `ComponentActivity` を直接継承している。

### 8.2 確認の結果

エミュレータ（Pixel 10 Pro、Android 17）で確認した。実機（タブレット）では、まだ確認していない。

| # | 項目 | 結果 |
|---|---|---|
| 1 | タスクから表示し、結果を待てる | OK。OK で POSITIVE と入力内容、Cancel や背景のタップで NEGATIVE が返る |
| 2 | 回転しても消えず、`rememberSaveable` も残る | OK。Activity が作り直されたことをログ（relaunch）で確認。ViewModel 側と `rememberSaveable` 側の入力内容がどちらも残った。OVERLAY と WINDOW の両方で確認 |
| 3 | 画面の外から、前面の Activity に出せる | OK。別スレッドで 3 秒待ってから `launch` したタスクのダイアログが、その間に開いた SubActivity に出た。逆に、待っている間に SubActivity を閉じると、前面に戻った MainActivity に出た |
| 4 | キーボードに合わせて動く | OK。OVERLAY と WINDOW の両方で、`WindowInsets.safeDrawing`（IME を含む）の内側に配置するだけで、ダイアログがキーボードの上に移動した。android-dialog の `BY_GLOBAL_LAYOUT` のような回避策は、少なくともこの環境では不要 |
| 5 | ドラッグで動かせ、画面内に収まる。回転しても位置が保たれる | OK。画面の外まで引っ張っても、安全領域の内側で止まる。回転後も、ずらした位置が新しい画面の範囲内に収められて保たれる |
| 6 | ファイルピッカーを開いている間に回転しても、結果が返る | OK。ピッカーから戻ったときに MainActivity が作り直され（ログで確認）、選んだファイルの URI がタスクに返った。ピッカーが 2 回開くこともなかった |

その他の挙動：

- 戻るキーは、キーボードが出ていればまずキーボードだけを閉じる。もう一度押すとダイアログをキャンセルする。
- クラッシュはなかった（`logcat -b crash` は空）。

### 8.3 試作で見つかった問題と対応

| 問題 | 対応 |
|---|---|
| 外枠の中のタップ（入力欄など）が、背景の「タップでキャンセル」にも届いた | 修正済み。背景のタップ処理で、位置が外枠の外かどうかを座標で判定するようにした |
| WINDOW のとき、背景が OVERLAY より暗い（別ウィンドウ自体の暗さと、ライブラリの背景色が重なる） | フェーズ 4 で、WINDOW のときは別ウィンドウ側の暗さを切る |
| 縦長の画面で、外枠が画面の左右の端に接する | フェーズ 4 で、`noDialogMargin` の既定の余白として入れる |
| ボタンの文字（OK、Cancel など）が英語の固定文字列 | フェーズ 2 で文字列リソースにする |
| `UtLog` の debug 出力が logcat に出ない | android-logger の設定を確認する（動作には影響しない） |

### 8.4 名前（確定）

android-dialog と区別でき、移行中の boodroid で import が紛らわしくならない名前にした。

| 役割 | 名前 |
|---|---|
| タスク | `UtComposeTask`（`UtComposeTask.launch(name) { … }`） |
| 管理 | `UtComposeTaskManager` |
| ダイアログの基底クラス | `UtComposeDialog` |
| ホスト | `UtComposeDialogHost { … }`（画面を包む形） |
| 外枠 | `UtDialogFrame`（内部。ヘッダとフッタのスロットを公開するときに見直す） |
| ダイアログの中の ViewModel | 標準の `viewModel<T>()`（2.4） |
| ActivityResult | `launchForResult(contract, input)` と、よく使うものの便利関数（`openDocument` など） |

### 8.5 まだ確かめていないこと

- 実機（タブレット）での確認。
- 「アクティビティを保持しない」設定のように、回転以外の理由で Activity が破棄された場合。
- ピッカーをキャンセルした場合（結果が null で返るはず）。
- ホストのない Activity が前面にある場合。待ち続けるのは仕様どおりだが、ログで警告を出すかどうか。
- Activity が作り直されずに閉じられた（ユーザーが戻るキーで閉じた）ときに、起動済みの ActivityResult の要求が待ち続ける問題。フェーズ 1 で、ホストが 1 つもなくなったら要求をキャンセルするなどの対処を決める。

## 9. フェーズ 1 の結果（2026-12-23）

### 9.1 作ったもの

| 機能 | API | 内容 |
|---|---|---|
| 結果を返すタスク | `UtComposeTask.awaitResult(name) { … }` | タスクの結果を返す。待っている側がキャンセルされても、タスクは続く。同じ名前のタスクが実行中なら `UtTaskBusyException`。タスク内の例外は呼び出し側に投げる |
| 終わりを待たないタスク | `UtComposeTask.launch(name) { … }` | 同じ名前のタスクが実行中なら何もせず、その Job を返す（`allowSequential = true` なら終わるのを待って始める）。タスク内の例外はログに出して捨てる |
| タスクのキャンセル | `UtComposeTaskManager.cancel(name)` | 表示中のダイアログも閉じられる（表示要求が取り除かれる） |
| サブタスク（待たない） | `task.launchSubTask { … }` | タスク名は `親の名前#連番`。親の子のコルーチンなので、親がキャンセルされると一緒に終わる。親はサブタスクが終わるまで完了しない |
| サブタスク（待つ） | `task.awaitSubTask { … }` | 呼び出したコルーチンの中で動かし、結果を返す。`confirmToCompletePositive` の中から確認用のダイアログを出す用途 |
| タスクに結び付く ViewModel | `UtComposeTaskViewModel` | `createViewModel()` やダイアログの中の `viewModel()` で作ると、`task` が設定される。`launchSubTask` でメッセージボックスなどを開ける |
| ViewModel の片付け | — | タスクの Job が、サブタスクを含めてすべて終わったときに ViewModelStore を片付ける |
| ダイアログからタスクを使う | `UtComposeDialog.owner` | ダイアログを表示しているタスク |
| 確認中の二度押し防止 | `UtComposeDialog.onPositive()` | 確認（`confirmToCompletePositive`）はタスクの子のコルーチンで動かし、確認中にもう一度押されても無視する。確認中の例外はログに出し、タスク全体を失敗させない |
| 結果が届かない ActivityResult | `UtActivityResultLostException` | 結果を受け取るはずの Activity が（作り直しではなく）終了したとき、待ち続けずにこの例外を投げる |
| ホストがないときの警告 | — | 表示要求を登録したとき、前面のホストがなければ警告をログに出す。条件に合わないホストが前面なら、その旨をログに出す |

### 9.2 確認の結果

**単体テスト:** 18 件を追加し、前面のホストの判定の 4 件と合わせて 22 件すべて通った。追加した 18 件の内訳は次のとおり。

- 同じ名前のタスクの扱い
- 結果を返す形と例外
- ViewModel の片付けとタスクの結び付け
- ダイアログの表示要求の登録と削除、`confirmToCompletePositive`、キャンセル時の後始末
- サブタスク（名前、親子のキャンセル、親が子を待つこと、`awaitSubTask`、確認からの利用）
- 終了した Activity の ActivityResult を失敗させること

**エミュレータ**（Pixel 10 Pro、Android 17）**:** サンプルの入力ダイアログに「ヘルプ」ボタンと、OK を押したときの確認を加えて確かめた。

| 項目 | 結果 |
|---|---|
| ViewModel の `launchSubTask` からダイアログを開く | OK。親の上に重なって表示され、タスク名は `input-OVERLAY#1`。子を閉じても親は残る |
| 親子 2 つのダイアログを表示したまま回転 | OK。両方とも残る |
| `confirmToCompletePositive` から `awaitSubTask` で確認を出す | OK。ViewModel 欄が空なら警告が出て、閉じても親は閉じない。確認を表示したまま回転しても残る。欄を埋めて OK を押すと POSITIVE で閉じる |
| ファイルピッカーで何も選ばずに戻る | OK。null が返る |
| クラッシュ | なし |

### 9.3 まだ確かめていないこと

- **回転以外の理由で Activity が破棄された場合（「アクティビティを保持しない」）:** 設定をオンにして試したが、エミュレータでは MainActivity が破棄されなかった（イベントログで確認）。このため確認できていない。設定は元に戻した。
- **`UtActivityResultLostException` の実機での発生:** 単体テストでだけ確認している。結果を受け取る Activity が終了する状況を、実機やエミュレータで作れていない。
- **実機（タブレット）での確認。**

### 9.4 フェーズ 2 へ持ち越すこと

- 親子のダイアログを重ねると、背景の暗さも重なる。`parentVisibilityOption` で親を隠す（フェーズ 2 の予定どおり）。
- フェーズ 0 で見つかった問題（WINDOW の二重の暗さ、画面端の余白、ボタンの文字列）。

## 10. フェーズ 2 の結果（2026-12-23）

### 10.1 外枠

android-dialog の `dialog_frame` を調べ、その構成に合わせて作り直した。フェーズ 0 の試作では左右のボタンをヘッダに置いていたが、android-dialog（v7）ではボタンはフッタにある。

```
┌──────────────────────────────────┐
│ タイトル                       × │ ← ヘッダ（× は useCompactCloseButton のとき）
├──────────────────────────────────┤
│ Content()                        │
├──────────────────────────────────┤
│ [オプション]      [左ボタン][右ボタン] │ ← フッタ
└──────────────────────────────────┘
```

| 部分 | 内容 |
|---|---|
| ヘッダ | タイトルは 1 行で、長いときは文字を自動で縮める（android-dialog は Viewbox で縮めていた）。ドラッグはヘッダで受け付ける |
| 閉じるボタン | `useCompactCloseButton` のとき、ヘッダの右端に × を出す。アイコンはライブラリに依存しないよう ImageVector で定義した |
| 中身の余白 | 8dp（画面の短い辺が 600dp 以上なら 12dp）。android-dialog の dimens と同じ |
| フッタ | 左端にオプションボタン（`optionButtonWithAccent` なら枠付き）、右に左ボタン・右ボタン |
| 色 | MaterialTheme から取る（ヘッダ `surfaceContainerHighest`、フッタ `surfaceContainer`、中身 `surface`）。設定で変えられるようにするのはフェーズ 4 |

### 10.2 追加したプロパティと関数

| 名前 | 内容 |
|---|---|
| `ButtonType` | 文字列リソースで指定するように変更。OK、DONE、CLOSE、YES、POSITIVE_BACK、CANCEL、NO、BACK、NEGATIVE_CLOSE と、`custom(...)` |
| 文字列リソース | `values`（英語）と `values-ja`（日本語）。android-dialog は英語だけだった |
| `optionButtonType`、`optionButtonWithAccent`、`onOptionButtonTapped()` | オプションボタン。押したときの既定の動きは NEUTRAL で閉じる（android-dialog には既定の動きがなく、サブクラスが自分でリスナーを付けていた） |
| `leftButtonEnabled` / `rightButtonEnabled` / `optionButtonEnabled` ★ | ボタンの有効・無効。android-dialog で `leftButton` などの View を直接触っていた用途の置き換え |
| `noHeader` / `noFooter` / `useCompactCloseButton` / `invisibleBuiltInButton` | android-dialog と同じ |
| `positiveCancellable` | 背景のタップや戻るボタンで閉じるとき、POSITIVE 扱いにする |
| `confirmToCompleteNegative()` | NEGATIVE で閉じてよいかの確認（suspend） |
| `parentVisibilityOption` | NONE / HIDE_AND_SHOW（既定）/ HIDE_AND_SHOW_ON_NEGATIVE / HIDE_AND_SHOW_ON_POSITIVE / HIDE_AND_LEAVE_IT。android-dialog と同じ。「親」は、子を表示した時点で一番上に表示されているダイアログ |

### 10.3 親の隠し方の実装

- 子を表示するときに、親の `hiddenByChild`（State）を true にし、子が閉じたときに `parentVisibilityOption` と子の結果に従って false に戻す。子がタスクのキャンセルで閉じた場合は NEGATIVE 扱い。
- ホストは、隠されているダイアログを背景ごと透明にする。描くのはやめないので、中身の状態（`remember`）はそのまま残る。隠すときにフォーカスを外し、親の入力欄のキーボードが子の上に残らないようにする。
- フェード（アニメーション）はフェーズ 4 で加える。

### 10.4 フェーズ 0 で見つかった問題の対応

| 問題 | 対応 |
|---|---|
| WINDOW のとき背景が二重に暗い | 修正済み。別ウィンドウ自体の暗さ（`setDimAmount(0f)`）を切った |
| ボタンの文字が英語の固定文字列 | 修正済み。文字列リソースにした |
| 画面端の余白 | フェーズ 4 で対応（予定どおり） |

### 10.5 確認中に見つけて直した問題

| 問題 | 原因と対応 |
|---|---|
| 閉じられないダイアログ（`cancellable = false`）の表示中に戻るキーを押すと、Activity が終了してアプリが閉じた | 戻るキーの受け取りを `cancellable` のときだけにしていたため、キーが Activity まで届いていた。ダイアログの表示中は常に受け取り、閉じるかどうかはダイアログ側（`onCancelRequested`）で判断するようにした |
| WINDOW のダイアログから OVERLAY のダイアログを開くと、子が親のウィンドウの下に隠れて見えず、操作もできなくなった | OVERLAY は Activity の画面の中に描くため、別ウィンドウの下になる。WINDOW のダイアログより上に開くダイアログは、自動的に WINDOW で描くようにした |

### 10.6 確認の結果

**単体テスト:** 10 件を追加し、全 32 件が通った。追加したのは次のとおり。

- 親の隠し方の 5 つのオプション
- 子がキャンセルされた場合
- ボタンの振り分け
- オプションボタンの既定の動き
- `confirmToCompleteNegative`
- `cancellable` / `positiveCancellable`

**エミュレータ**（Pixel 10 Pro、Android 17）**:** サンプルに「外枠の例」と「閉じるボタン」を追加して確かめた。

| 項目 | 結果 |
|---|---|
| 長いタイトル | OK。文字が縮んで 1 行に収まる |
| フッタのボタン | OK。左端に枠付きの「リセット」、右に Cancel と Done |
| ボタンの有効・無効 | OK。入力が空の間は Done が押せず、入力すると押せる |
| オプションボタン | OK。閉じずに入力をリセットする（`onOptionButtonTapped` をオーバーライド） |
| `confirmToCompleteNegative` と `HIDE_AND_SHOW_ON_NEGATIVE` | OK。Cancel で確認が出て、親は隠れる（背景の暗さは 1 段）。「No」で親が入力内容ごと再表示され、「Yes」で NEGATIVE で閉じる |
| 閉じるボタン（×）だけのダイアログ | OK。背景のタップでも戻るキーでも閉じず、× で NEGATIVE で閉じる |
| WINDOW の背景 | OK。OVERLAY と同じ暗さ |
| WINDOW の親から子を開く | OK。親を隠さない設定では親の上に子が重なり、隠す設定では子だけが表示される。子を閉じると親が戻る |
| クラッシュ | なし |

### 10.7 まだ確かめていないこと

- 実機（タブレット）での確認。
- 親子のダイアログを表示したままの回転（フェーズ 1 では OVERLAY で確認済み。WINDOW と、隠れた親の組み合わせは未確認）。

## 11. フェーズ 3 の結果（2026-12-23）

### 11.1 名前

- 拡張関数は android-dialog と同じ名前・同じ引数にした：`showConfirmMessageBox`、`showOkCancelMessageBox`、`showYesNoMessageBox`、`showThreeChoicesMessageBox`、`showSingleSelectionBox`、`showRadioSelectionBox`、`showMultiSelectionBox`。レシーバが `UtComposeTask` なので、移行中に android-dialog の同名の関数（レシーバは `IUtImmortalTask`）と一緒に import しても衝突しない。移行は import を替えるだけで済む。
- クラスは android-dialog の `UtMessageBox` などと取り違えないように、`UtComposeMessageBox`、`UtComposeSingleSelectionBox`、`UtComposeRadioSelectionBox`、`UtComposeMultiSelectionBox` とした（共通の基底は `UtComposeSelectionBoxBase`）。
- `@StringRes` を取るオーバーロードも用意した（0 は null 扱い）。文字列は `UtComposeTaskManager.application` から取る。

### 11.2 作り

- どれも `UtComposeDialog` の派生で、外枠は通常のダイアログと共通。AlertDialog は使わない。
- ボタンの対応：右 = POSITIVE、左 = NEGATIVE、3 択の NEUTRAL は左端のオプションボタン。
- タイトルが null のときはヘッダを出さない。
- 確認（OK だけ）は、背景のタップや戻るキーで閉じても POSITIVE 扱い（`positiveCancellable`）。
- 単一選択は OK ボタンなしで、項目のタップで閉じる。ラジオ・複数選択は OK で決める。選択状態はダイアログのオブジェクトに持つので回転しても残る。
- ラジオ・複数選択の `cancelLabel`：既定（`""`）は標準の「キャンセル」、null ならキャンセルボタンなし（android-dialog と同じく null で消える。既定値は Context なしで決められないので `""` を標準の印にした）。
- 戻り値は android-dialog と同じ（単一・ラジオはキャンセルで -1、複数はキャンセルで空の配列、3 択は Status）。`items` は `Array<String>` と `List<String>` の両方を受ける。

### 11.3 外枠の変更

- 中身が長いとき（長い文章、項目の多い一覧）に、フッタが画面の外に押し出されないよう、中身の領域を残りの高さに収めるようにした（`weight(1f, fill = false)`）。中身の側でスクロールする（メッセージと選択の一覧は `verticalScroll`）。

### 11.4 確認の結果

**単体テスト:** 12 件を追加し、全 44 件が通った（ボタンの構成、結果の値、キャンセル時の値、`cancellable` の既定値、ラベルの指定、キャンセルボタンなし）。

**エミュレータ**（Pixel 10 Pro、Android 17）**:** サンプルに「メッセージボックス」「単一選択」「ラジオ選択」「複数選択」を追加して確かめた。

| 項目 | 結果 |
|---|---|
| 確認 | OK。OK だけ。背景のタップで閉じる |
| OK / キャンセル | OK。OK で true |
| はい / いいえ（タイトルなし） | OK。ヘッダなし。背景のタップでは閉じない。No で false |
| 3 択 | OK。左端にスキップ、右に中止・再試行。スキップで NEUTRAL |
| 長い文章 | OK。ヘッダとフッタが残り、中身がスクロールする |
| 単一選択（30 項目） | OK。スクロールでき、タップした項目の位置が返る |
| ラジオ選択 | OK。初期選択の表示、選択の変更、回転しても選択が残る、OK で位置が返る |
| 複数選択（キャンセルなし） | OK。チェックした項目が返る |
| 既存のダイアログ（外枠の例） | OK。外枠の変更の影響なし |

**確認中に直したもの:** 3 択の NEUTRAL のボタンが太字になっていた（positive 扱いにしていた）ので、通常の太さにした。

### 11.5 まだ確かめていないこと・持ち越し

- 実機（タブレット）での確認。
- 画面端の余白（ダイアログが画面幅いっぱいになる）は、予定どおりフェーズ 4 で対応する。

## 12. フェーズ 4 の結果（2026-12-23）

### 12.1 追加したプロパティ（UtComposeDialog）

| プロパティ | 内容 |
|---|---|
| `widthOption` | `COMPACT`（既定）/ `FULL` / `FIXED(dp)` / `LIMIT(dp)`。数値は android-dialog と同じく dp の Int |
| `heightOption` | `COMPACT`（既定）/ `FULL` / `FIXED(dp)` / `LIMIT(dp)` / `AUTO_SCROLL`。`CUSTOM` はなし（5.3 のとおり） |
| `gravityOption` | `CENTER`（既定）/ `RIGHT_TOP` / `LEFT_TOP` / `CUSTOM` |
| `customPosition` | `CUSTOM` のときの位置（`DpOffset`）。android-dialog の `customPositionX/Y`（px）をまとめて dp にした |
| `clipVerticalOnDrag` / `clipHorizontalOnDrag` | android-dialog と同じ。false なら、横は幅の半分まで、下は 50dp を残してはみ出せる |
| `animationEffect` | 表示・非表示のフェード |
| `scrollable` | 外枠が中身を縦スクロールで包む。`AUTO_SCROLL` のときは常に包む |
| `bodyPadding` | 中身のまわりの余白（`PaddingValues`）。null なら既定（スマホ 8dp、タブレット 12dp） |
| `noDialogMargin` | 画面の端との余白を付けない |
| `guardColor` / `bodyGuardColor` | 背景と中身の覆いの色（`UtGuardColor`。固定の色か、テーマから取る色） |
| `bodyGuardVisible` ★ / `centerProgressVisible` ★ / `progressOnTitleBar` ★ | 中身の覆い、中央の進捗リング、タイトルバーの進捗リング |
| `keyboardAdjust` | `NONE` / `RESIZE`（既定）/ `PAN` |
| `windowInsets` | ダイアログを置く領域から除く部分。既定は `WindowInsets.safeDrawing` |
| `onKeyEvent(event)` | オーバーライドしてキーを処理する |
| `Header()` / `Footer()` | オーバーライドしてヘッダ・フッタを差し替える。既定のものは `UtDialogFrameDefaults.Header/Footer(dialog)` で呼べる |
| `BoxScope.BodyGuardContent()` | オーバーライドして、中身の覆いの上に描くもの（進捗の詳しい表示など）を差し替える |

**UtComposeDialogConfig**（全体の既定値）：`animationEffect`、`fadeInDuration`（300ms）、`fadeOutDuration`（400ms）、`draggable`、`displayMode`、`keyboardAdjust`、`defaultGuardColor`、`defaultGuardColorOfCancellableDialog`、`defaultBodyGuardColor`、`dialogMarginOnPortrait`（20/40/20/40dp）、`dialogMarginOnLandscape`（40/20/40/20dp）、`compactMinWidth`（280dp）、`bodyPadding`、`frameShape`、`frameTonalElevation`、`frameShadowElevation`。

### 12.2 android-dialog と違うところ・決めたこと

- **既定値を android-dialog に合わせた。**
  - `draggable` の既定を false にした（フェーズ 2 までは true だった）。サンプルの入力ダイアログでは true にしている。
  - 背景（ガード）の色：閉じられるダイアログは透明、閉じられないダイアログはテーマの文字の色で暗くする（`THEME_DIM`）。フェーズ 3 までは、どちらも黒の 32% だった。
  - 画面の端との余白：縦向き 20/40dp、横向き 40/20dp。
- **`FIXED` / `LIMIT` は、外枠全体の大きさに効く。** android-dialog は中身の領域の大きさに効いていた。違いは中身の余白とヘッダ・フッタの分だけ。
- **`COMPACT` の幅には最小値（280dp）を付けた。** ボタンが窮屈にならないように。`UtComposeDialogConfig.compactMinWidth` で変えられる。
- **メッセージボックスと選択ボックスの幅。** フェーズ 3 までは外枠に上限（560dp）を付けていたが、外枠は `widthOption` に従うようにした。代わりに、メッセージは文字の幅に上限（560dp）を付け、選択ボックスは `LIMIT(560)` にした。
- **フェードアウト。** 閉じたあと、フェードアウトが終わってから表示要求を外し、`showDialog` が戻る（android-dialog も、フェードアウトのあとに閉じていた）。ホストに描かれていないとき、`animationEffect` が false のときは待たない。終わりの合図が来ないときは、`fadeOutDuration` + 300ms で打ち切る。回転で作り直したときは、もう一度フェードインしない。
- **フォーカス。** 表示中は外枠にフォーカスを置く。ハードウェアキーボードで下の画面を操作できないようにするためと、`onKeyEvent` を受け取るため。子ダイアログに隠れたら外し、戻ったら置き直す。
- **`keyboardAdjust` の検出方式の選択（`BY_WINDOW_INSETS` / `BY_GLOBAL_LAYOUT`）はなくした。** WindowInsets の ime で足りる（フェーズ 0 で OVERLAY・WINDOW とも確認済み）。

### 12.3 使い方の注意（ドキュメントに書くこと）

- ViewModel の値で `bodyGuardVisible` などを切り替えるとき、値を `SideEffect { }` の中でだけ読むと、値が変わっても再コンポーズされない（`by` で受けた値は、使ったところで読まれるため、読み取りが記録されない）。`val busy = vm.busy.collectAsState().value` のように、コンポーズ中に値を取り出しておく。確認中にサンプルでこの問題にはまった（ライブラリの問題ではない）。

### 12.4 確認の結果

**単体テスト:** 8 件を追加し、全 52 件が通った。追加したのは次のとおり。

- ドラッグの範囲（範囲が狭すぎる場合を含む）
- UtComposeDialogConfig の値が、ダイアログを作った時点で使われること
- 既定値が android-dialog と同じであること
- フェードアウトの待ち方（描かれていないときは待たない／合図で終わる／時間で打ち切る／アニメーションなしなら待たない）

**エミュレータ**（Pixel 10 Pro、Android 17）**:** サンプルに「表示オプション」を追加した。幅、高さ、位置、キーボードの扱い、中身の行数をラジオ選択で選んでから、ダイアログを開く。

| 項目 | 結果 |
|---|---|
| 画面の端との余白 | OK。縦向き・横向きとも、設定どおり |
| 背景の色 | OK。閉じられるダイアログは透明、閉じられないダイアログは暗い |
| COMPACT × COMPACT、40 行 | OK。中身がスクロールし、ヘッダとフッタが残る |
| FIXED(300) × LIMIT(400)、RIGHT_TOP | OK。約 300dp × 400dp で右上に表示 |
| FULL × FULL | OK。余白の内側いっぱい |
| ドラッグ | OK。余白の内側に収まる。子ダイアログを閉じて戻った親は、ずらした位置のまま |
| RESIZE | OK。キーボードの上に収まるように動く |
| PAN | OK。画面の下にずらしたダイアログが、大きさを変えずにキーボードの上に動く |
| 中身の覆いと進捗 | OK。覆い、中央の進捗リングと数字（`BodyGuardContent` のオーバーライド）、タイトルバーの進捗リングが出て、OK ボタンが押せなくなる。終わると元に戻る |
| 処理中の回転 | OK。覆いと進捗が残り、横向きの余白になる |
| フッタの差し替え | OK。既定のフッタの上に説明の行を足した |
| `onKeyEvent` | OK。F1 キーでログが出る |
| WINDOW | OK。ドラッグ、子ダイアログの表示・復帰 |
| 既存のダイアログ・メッセージボックス | OK。外枠の変更の影響なし |

### 12.5 まだ確かめていないこと

- 実機（タブレット）での確認。タブレットでは中身の余白が 12dp になる。
- `GravityOption.CUSTOM`、`clipXxxOnDrag = false`、`keyboardAdjust = NONE`、`windowInsets` の変更。どれも配置の計算は単純だが、端末では試していない。
- 入力欄にフォーカスがないときの `onKeyEvent`（外枠がフォーカスを持つので届くはず）。

## 13. フェーズ 5 の結果（2026-12-23）

### 13.1 作ったもの

`UtComposeTask` の拡張関数（`UtComposeTaskActivityResult.kt`）。名前は `ActivityResultContracts` に合わせた。Activity に broker を登録しておく必要はない（ホストが要求ごとにランチャーを用意する。フェーズ 0 の仕組みのまま）。

| android-dialog | このライブラリ | キャンセルのとき |
|---|---|---|
| `UtOpenFilePicker.selectFile` | `openDocument(vararg mimeTypes)` | null |
| `UtOpenMultiFilePicker.selectFiles` | `openMultipleDocuments(vararg mimeTypes)` | 空のリスト |
| `UtOpenReadOnlyFilePicker.selectFile` | `getContent(mimeType)` | null |
| `UtOpenReadOnlyMultiFilePicker.selectFiles` | `getMultipleContents(mimeType)` | 空のリスト |
| `UtCreateFilePicker.selectFile(name, mimeType)` | `createDocument(initialFileName, mimeType)` | null |
| `UtDirectoryPicker.selectDirectory` | `openDocumentTree(initialUri)` | null |
| `UtMediaFilePicker.selectMediaFile` / `selectImage` / `selectVideo` | `pickVisualMedia(mediaType)` / `pickImage()` / `pickVideo()`、`pickMultipleVisualMedia(mediaType, maxItems)` | null／空のリスト |
| `UtPermissionBroker.requestPermission` | `requestPermission(permission)` | false |
| `UtMultiPermissionsBroker.Request` | `requestPermissions { add(…); addIf(…) }` | false |
| `UtPermissionBroker.isPermitted` | `isPermissionGranted(context, permission)` | ― |

- `openDocument` は `UtComposeTask` のメンバーから拡張関数に移した（呼び方は変わらない。import が要るようになった）。
- `requestPermission` は、すでに与えられていれば何も表示せずに true を返す。`requestPermissions` は、すでに与えられている権限を要求に含めず、要求するものがなければ何も表示しない。`required = false` の権限は、与えられなくても全体を失敗にしない（android-dialog と同じ）。同じ権限を 2 回加えたら、どちらかが required なら required。
- android-dialog の picker は、インテントを `Intent.createChooser` で包んでいた。このライブラリでは包まない（ファイル選択の画面がそのまま開く）。

### 13.2 確認の結果

**単体テスト:** 12 件を追加し、全 64 件が通った。各関数が正しい contract と入力で要求を出すこと、キャンセル時の値、権限の一覧の作り方と判定を確かめた。

**エミュレータ**（Pixel 10 Pro、Android 17）**:** サンプルの「ファイルを選ぶ」を「ActivityResult」に置き換え、単一選択で関数を選んで試せるようにした。

| 項目 | 結果 |
|---|---|
| `openDocument` のキャンセル | OK。null |
| `createDocument` | OK。初期のファイル名が表示され、保存した URI にテキストを書けた。ファイル選択の画面を開いたまま回転しても、結果が届いた |
| `openDocument` | OK。上で書いたファイルを選び、内容を読めた |
| `openDocumentTree` | OK。選んだフォルダの URI が返る |
| `pickImage` | OK。Photo Picker が開き、キャンセルで null |
| `requestPermission`（カメラ） | OK。許可で true。2 回目は何も表示せずに true |
| `requestPermissions`（カメラ＋マイク任意） | OK。許可済みのカメラは要求せず、マイクだけを要求した。マイクを拒否しても true（任意のため）。カメラも拒否すると false |

確認のあと、作ったファイルを消し、サンプルの権限を取り消した。

### 13.3 まだ確かめていないこと

- 実機（タブレット）での確認。
- `openMultipleDocuments`、`getContent`、`getMultipleContents`、`pickMultipleVisualMedia` の端末での操作（単体テストのみ）。
- 権限の要求中の回転（ファイル選択と同じ仕組みなので届くはず）。

## 14. フェーズ 6 の結果（ドキュメント）

### 14.1 書いたもの

| ファイル | 内容 |
|---|---|
| `README.md` / `README-ja.md` | 解決する問題、特徴、導入（JitPack `com.github.toyota-m2k:android-compose-dialog:<tag>`）、最小の例、ドキュメントへの案内。「計画中」の README を置き換えた |
| `doc/tutorial-ja.md` / `tutorial.md` | 仕組み、ホスト、最初のダイアログ、タスクと結果、ViewModel、閉じる前の確認、子ダイアログ、大きさと位置、処理中の表示、メッセージボックス、ファイル選択・権限、画面の外からの表示、全体の設定 |
| `doc/reference-ja.md` / `reference.md` | 公開 API の一覧（ホスト、タスク、ViewModel、ダイアログのプロパティ、設定、UtGuardColor、メッセージボックス、ActivityResult、例外） |
| `doc/migration-ja.md` / `migration.md` | android-dialog との考え方の違い、共存、書き換えの例、API の対応表、なくなったもの、注意 |

日本語を元に書き、英語はその訳。ビルドと単体テスト（64 件）は通っている。

### 14.2 残り

- 0.1.0 のリリース（タグと GitHub リリース）と、JitPack でのビルドの確認。
- boodroid の移行（§ フェーズ 6 の順序どおり）。

## 15. ActivityResult の結果が届かない問題の修正（0.1.1 の次の版）

android-camera の移行で見つかった。どちらも、結果が届かずに `launchForResult` が待ち続けた。

| 状況 | 原因 |
|---|---|
| `UtComposeDialogHost` のある画面を `launchForResult` で開く | 開いた画面のホストが前面になると、起動したホストの受け取り口（`rememberLauncherForActivityResult`）が composition から外れた |
| 画面の `onCreate` で `requestPermission` などを呼ぶ | まだ前面扱いの、呼び出し元の画面のホストが起動し、その直後に前面が替わって受け取り口が外れた |

直したこと：

- 要求ごとに、起動して結果を受け取るホストを 1 つに決め（`UtActivityResultRequest.claim`）、前面のホストが替わっても変えない。すべてのホストが `Launcher` を呼び、決まったホストだけが `ActivityResultRegistry` に登録する。
- ホストに、Activity が作り直されても変わらない ID を持たせた（`rememberSaveable`）。作り直されたホストは、同じ ID と同じ登録キーで結果を引き継ぐ。
- 前面のホストでも、画面が RESUMED でなければ起動しない。次の画面の `onCreate` の時点で呼び出し元は PAUSED なので、次の画面が前面に来てから起動される。

公開 API は変えていない。

サンプルの「ActivityResult」に 2 項目を加え、エミュレータ（Pixel 10 Pro、API 37）で確かめた。0.1.1 では上の 2 つとも結果が届かず、修正後は届いた。修正後は次も OK：開いた画面での回転、権限の画面が出ている間の回転、「アクティビティを保持しない」、戻るキーでのキャンセル、ファイル選択中の回転、カメラとマイクの権限をまとめて要求（マイクは拒否）。

## 16. COMPACT の幅が画面いっぱいになる問題の修正（0.1.2 の次の版）

android-camera の移行で見つかった。`WidthOption.COMPACT` のダイアログが、中身に合わせた幅にならず、`FULL` と同じ幅になっていた。中身は左上に置かれるので、右側に大きな余白ができた。

**原因：** 外枠はヘッダ・中身・フッタを `Column` で並べ、最も広いものに合わせていた。ヘッダのタイトルとフッタのオプションボタンの場所が `weight(1f)` を持ち、使える幅をすべて取るので、外枠も広がった。

**直したこと：** 3 つを専用の `Layout`（`UtDialogFrame.kt` の `FrameLayout`）で並べる。`COMPACT` のときは、先に中身の幅を測り、ヘッダとフッタをそれに揃える。

- タイトルやボタンの方が広ければ、それが収まる幅まで広げる。最大は画面の幅。
- `IntrinsicSize.Max` は使わない。中身に `LazyColumn` など（SubcomposeLayout）があると例外になる。固有の幅は、ヘッダとフッタにだけ尋ねる。
- `Header()` / `Footer()` のオーバーライドに SubcomposeLayout があって固有の幅を答えられないときは、従来どおり画面の幅にする。
- 中身に `fillMaxWidth` があるとき（選択ボックスなど）は、従来どおり画面の幅になる。

公開 API は変えていない。ただし `COMPACT` は既定値なので、`widthOption` を指定していないダイアログやメッセージボックスも、中身が狭ければ幅が狭くなる。

サンプルに「COMPACT の幅」を加え、エミュレータ（Pixel 10 Pro、API 37）の縦横で確かめた。
