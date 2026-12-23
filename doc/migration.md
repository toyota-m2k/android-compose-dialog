# Migrating from android-dialog

<div align="right">
EN | <a href="./migration-ja.md">JA</a>
</div>

A correspondence table and a migration path for apps that use [android-dialog](https://github.com/toyota-m2k/android-dialog) (UtDialog) and are moving to Compose.

## 1. Differences in approach

| | android-dialog | android-compose-dialog |
|---|---|---|
| Dialog | DialogFragment (`UtDialog`) | A composable drawn by the host (`UtComposeDialog`) |
| Content | Build a View in `createBodyView()` | `@Composable fun Content()` |
| Settings | Set in `preCreateBodyView()`, saved with `by bundle.xxx` | Set in `init`. The dialog object lives on the task side and is not recreated, so nothing has to be saved |
| Activity | Derive from `UtMortalActivity` (AppCompatActivity) | Put `UtComposeDialogHost { }` in any `ComponentActivity` |
| Task | `UtImmortalTask.launchTask { }` | `UtComposeTask.launch(name) { }` |
| ViewModel | Create a `UtDialogViewModel` with `createViewModel`, get it in the dialog with `getViewModel()` | Create any ViewModel (`UtComposeTaskViewModel` recommended) with `createViewModel`, get it in the dialog with the standard `viewModel()` |
| Showing data | android-binding's Binder | `collectAsState()` |
| File pickers / permissions | Register a `UtActivityBroker` in the Activity | Just call the task's extension functions |

## 2. Using both libraries together

During migration, both libraries can be in the same app.

- An Activity that still derives from `UtMortalActivity` can have `setContent { UtComposeDialogHost { … } }`. The two mechanisms do not interfere with each other.
- The message box functions have the same names, but their receivers differ (`IUtImmortalTask` and `UtComposeTask`), so importing both does not cause conflicts.
- However, a new dialog cannot be shown from an old task (`UtImmortalTask`), and vice versa. When you migrate a dialog, also rewrite the `launchTask` that calls it with the new API.
- In an Activity whose screen is still made of Views (`setContentView`), put the host in a `ComposeView` laid over the screen. While no dialog is shown, taps reach the screen below. If you rebuild the screen (call `setContentView` again), keep the host's `ComposeView` in an outer `FrameLayout` so that it is not recreated.

  ```kotlin
  val frame = FrameLayout(this)
  frame.addView(binding.root)
  frame.addView(ComposeView(this).apply {
      consumeWindowInsets = false     // let the screen below receive insets too
      setContent { AppTheme { UtComposeDialogHost {} } }
  })
  setContentView(frame)
  ```
- An old dialog (a DialogFragment, which is a separate window) covers a new `OVERLAY` dialog opened while it is shown. Give new dialogs opened from old dialogs `displayMode = DisplayMode.WINDOW` (you can change it back once the caller is migrated too).

We recommend migrating the simplest dialogs first. Once nothing uses the old dialogs, message boxes or brokers any more, you can remove the android-dialog dependency and change the Activity to `ComponentActivity`.

## 3. Example

**android-dialog:**

```kotlin
class NameDialog : UtDialogEx() {
    class NameViewModel : UtDialogViewModel() {
        val name = MutableStateFlow("")
    }
    private val viewModel by lazy { getViewModel<NameViewModel>() }

    override fun preCreateBodyView() {
        title = "Name"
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

**android-compose-dialog:**

```kotlin
class NameViewModel : UtComposeTaskViewModel() {
    val name = MutableStateFlow("")
}

class NameDialog : UtComposeDialog() {
    init {
        title = "Name"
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

## 4. API correspondence

### Tasks

| android-dialog | android-compose-dialog |
|---|---|
| `UtImmortalTask.launchTask { }` | `UtComposeTask.launch(name) { }` |
| `UtImmortalTask.awaitTaskResult { }` | `UtComposeTask.awaitResult(name) { }` |
| `showDialog(taskName) { FooDialog() }` | `showDialog(FooDialog())` |
| `createViewModel<T>()` | `createViewModel<T>()` |
| `getViewModel<T>()` (in a dialog) | `viewModel<T>()` (in `Content()`), `owner.createViewModel<T>()` (outside `Content()`) |
| `UtDialogViewModel.launchSubTask { }` | `UtComposeTaskViewModel.launchSubTask { }` |
| `UtDialogViewModel.awaitSubTask { }` | `task.awaitSubTask { }` (from a ViewModel), `owner.awaitSubTask { }` (from a dialog) |
| `UtImmortalTaskManager.application` | `UtComposeTaskManager.application` |

### Message boxes

The function names and parameters are the same. Change the import to `io.github.toyota32k.compose.dialog.*`. The differences are:

- Labels default to null (the standard text). Where you passed `UtStandardString.OK.text` etc. in android-dialog, you can omit it.
- For the radio and multi selection boxes, `cancelLabel` defaults to `""` (the standard "Cancel"). null still means no cancel button.
- `showThreeChoicesMessageBox` returns `UtComposeDialog.Status`.

### File pickers and permissions

`UtActivityBrokerStore` and `IUtActivityBrokerStoreProvider` are not needed. Call the functions directly in a task.

| android-dialog | android-compose-dialog |
|---|---|
| `UtOpenFilePicker().selectFile(mimeTypes)` | `openDocument(*mimeTypes)` |
| `UtOpenMultiFilePicker().selectFiles(mimeTypes)` | `openMultipleDocuments(*mimeTypes)` |
| `UtOpenReadOnlyFilePicker().selectFile(mimeType)` | `getContent(mimeType)` |
| `UtOpenReadOnlyMultiFilePicker().selectFiles(mimeType)` | `getMultipleContents(mimeType)` |
| `UtCreateFilePicker().selectFile(name, mimeType)` | `createDocument(name, mimeType)` |
| `UtDirectoryPicker().selectDirectory(initialPath)` | `openDocumentTree(initialUri)` |
| `UtMediaFilePicker().selectImage()` etc. | `pickImage()`, `pickVideo()`, `pickVisualMedia(type)` |
| `UtPermissionBroker().requestPermission(p)` | `requestPermission(p)` |
| `UtMultiPermissionsBroker().Request().add(…).execute()` | `requestPermissions { add(…) }` |

The android-dialog pickers wrapped the intent in a chooser; these do not.

### Dialog properties

| android-dialog | android-compose-dialog |
|---|---|
| `title`, `leftButtonType`, `rightButtonType`, option button, `optionButtonWithAccent` | Same (★ can be changed while shown) |
| Direct View operations such as `leftButton.isEnabled = …` | `leftButtonEnabled` etc. |
| `noHeader`, `noFooter`, `useCompactCloseButton`, `invisibleBuiltInButton` | Same |
| `widthOption`, `heightOption` | Same. No `HeightOption.CUSTOM`. `FIXED` and `LIMIT` apply to the whole frame (in android-dialog, to the content area) |
| `gravityOption`, `customPositionX/Y` | `gravityOption`, `customPosition: DpOffset` |
| `draggable`, `clipVerticalOnDrag`, `clipHorizontalOnDrag` | Same |
| `animationEffect` | Same |
| `scrollable` | Same |
| `bodyContainerMargin` (Int, all sides) | `bodyPadding: PaddingValues` |
| `noDialogMargin` | Same |
| `guardColor`, `bodyGuardColor` (`GuardColor`) | Same (`UtGuardColor`; `DIM`, `THEME_DIM`, `THEME_SEE_THROUGH` etc. keep their names) |
| Showing `bodyGuardView`, `dialogBodyGuardViewVisibility` | `bodyGuardVisible`, `centerProgressVisible`, `BodyGuardContent()` |
| Showing `progressRingOnTitleBar` | `progressOnTitleBar` |
| `cancellable`, `positiveCancellable` | Same |
| `isDialog` | `displayMode = OVERLAY / WINDOW` |
| `adjustContentForKeyboard`, `adjustContentsStrategy` | `keyboardAdjust = NONE / RESIZE / PAN` |
| `systemZoneOption`, `systemZoneFlags` | `windowInsets` |
| `parentVisibilityOption` | Same |
| Overriding `onKeyDown` | Overriding `onKeyEvent` |
| `confirmToCompletePositive()` | Now `suspend`, so it can show a message box to confirm |
| `onPositive()`, `onNegative()`, `complete()`, `status` | Same |
| `enableFocusManagement()` (UtFocusManager) | None. Use Compose's standard focus navigation and `FocusRequester` |

### Global settings

| android-dialog (`UtDialogConfig`) | android-compose-dialog (`UtComposeDialogConfig`) |
|---|---|
| `animationEffect`, `fadeInDuration`, `fadeOutDuration`, `draggable` | Same |
| `showInDialogModeAsDefault` | `displayMode` |
| `adjustContentForKeyboard`, `adjustContentsStrategy` | `keyboardAdjust` |
| `defaultGuardColor`, `defaultGuardColorOfCancellableDialog`, `defaultBodyGuardColor` | Same |
| `dialogMarginOnPortrait`, `dialogMarginOnLandscape` (`Rect`) | Same (`PaddingValues`) |
| `dialogTheme`, `dialogFrameId` | `frameShape` etc. Colors are taken from the app's theme (`MaterialTheme`) |
| `systemZoneOption`, `systemZoneFlags` | `windowInsets` per dialog |

## 5. What was removed

| android-dialog | Reason |
|---|---|
| `HeightOption.CUSTOM`, `calcCustomContainerHeight()` | Can be done by combining modifiers in the content |
| Saving values with `by bundle.xxx` | The dialog object is not recreated |
| `UtFocusManager` | Compose's standard focus navigation replaces it |
| `UtDialogEx`'s Binder | `collectAsState()` replaces it |
| `UtMortalActivity`, `UtMortalTaskKeeper`, `UtDialogOwnerStack` | Replaced by the host (`UtComposeDialogHost`) |
| `UtActivityBroker`, `UtActivityBrokerStore` | Replaced by the task's extension functions |
| `IUtDialogResultReceptor`, `doNotResumeTask` etc. | Mechanisms from the DialogFragment era and from when methods were put on the Activity |

## 6. Things to watch out for

- In `setContent`, put the host inside your theme. The frame colors are taken from the theme.
- When you switch `bodyGuardVisible` or `rightButtonEnabled` from a ViewModel value, reading the value only inside `SideEffect { }` does not trigger recomposition when it changes. Read it during composition with `collectAsState().value` ([tutorial, section 6](./tutorial.md#6-confirm-before-closing)).
- Run long operations in the ViewModel's `viewModelScope`. If you run them in `rememberCoroutineScope()`, they are cancelled on rotation.
