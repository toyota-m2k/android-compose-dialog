# Tutorial

<div align="right">
EN | <a href="./tutorial-ja.md">JA</a>
</div>

This tutorial walks through placing the host, writing dialogs and using them. The code is based on the examples in the [sample module](../sample).

## 1. How it works

The library separates two lifecycles.

- **Activity**: destroyed and recreated by rotation or by switching to another app.
- **Task (`UtComposeTask`)**: the operation from opening a dialog until the user decides. It continues even if the Activity is recreated.

The dialog object and the ViewModels it uses live on the task side. The `UtComposeDialogHost` on the Activity side only draws the dialogs requested by tasks. When the Activity is recreated, the host of the new Activity draws the same dialog again.

## 2. Place the host

In the `setContent` of each Activity that shows dialogs, wrap the whole screen with `UtComposeDialogHost`. Any subclass of `ComponentActivity` works.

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

- Place the host inside your theme (`MaterialTheme`). The colors of the dialog frame are taken from the theme.
- Each time the screen comes to the front (becomes RESUMED), the host registers itself as the "front host". Dialogs from tasks are drawn by the front host. If two Activities are stacked, the dialog appears on the one in front.

## 3. Your first dialog

Extend `UtComposeDialog`, configure the frame (title, buttons, etc.) in `init`, and write the content in `Content()`.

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

The frame is laid out as follows. The frame draws the header, footer and buttons, so each dialog only writes its content.

```
┌──────────────────────────────────┐
│ Title                          × │ ← header
├──────────────────────────────────┤
│ Content()                        │
├──────────────────────────────────┤
│ [Option]       [Left] [Right]    │ ← footer
└──────────────────────────────────┘
```

## 4. Show it from a task and receive the result

A dialog is shown by calling `showDialog()` in a task. `showDialog()` suspends until the dialog is closed and returns the closed dialog. Its `status` tells you the result.

```kotlin
Button(onClick = {
    UtComposeTask.launch("message") {
        val dlg = showDialog(MessageDialog("Hello"))
        if (dlg.status.ok) { /* ... */ }
    }
}) { Text("Show") }
```

- `UtComposeTask.launch(name) { }` starts a task and returns immediately. It can be called from any thread.
- If a task with the same name is already running, it does nothing (so that tapping a button repeatedly does not stack the same dialog). Pass `allowSequential = true` to wait for it to finish and then start.
- To receive a result on the calling side, use `UtComposeTask.awaitResult(name) { … }`. It returns the value of the block.

`status` is one of:

| status | Closed by |
|---|---|
| `POSITIVE` | a positive button (OK, Yes, Done, …) |
| `NEGATIVE` | a negative button (Cancel, No, …), the close button (×), tapping the background, or the back key |
| `NEUTRAL` | the option button (with its default behavior) |

Aliases such as `status.ok`, `status.yes` and `status.cancel` are also available.

## 5. Exchange data with a ViewModel

Keep the data entered in a dialog in a ViewModel. Create the ViewModel on the task side with `createViewModel()`. Inside the dialog's `Content()`, the standard `viewModel()` returns the same ViewModel. Because the ViewModel belongs to the task, it survives Activity recreation and is cleared when the task ends.

```kotlin
class InputViewModel : UtComposeTaskViewModel() {
    val text = MutableStateFlow("")
}

class InputDialog : UtComposeDialog() {
    init {
        title = "Input"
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
        val vm = createViewModel<InputViewModel>().apply { text.value = "initial" }
        if (showDialog(InputDialog()).status.ok) {
            save(vm.text.value)
        }
    }
}
```

- If the ViewModel extends `UtComposeTaskViewModel`, it can open child dialogs (section 7). A plain `ViewModel` also works.
- Small pieces of state can be kept with `rememberSaveable` inside `Content()`. They survive rotation.
- The dialog object itself is reused across Activity recreation, so settings can be kept in ordinary properties.

## 6. Confirm before closing

To check whether the dialog may close when a button is pressed, override `confirmToCompletePositive()` (or `confirmToCompleteNegative()`). Returning false keeps the dialog open. Since it is a suspend function, you can show a message box to confirm.

```kotlin
override suspend fun confirmToCompletePositive(): Boolean {
    val vm = owner.createViewModel<InputViewModel>()
    if (vm.text.value.isNotBlank()) return true
    owner.awaitSubTask { showConfirmMessageBox(null, "Please enter something.") }
    return false
}
```

`owner` is the task showing this dialog.

Buttons can be enabled or disabled while the dialog is shown (`leftButtonEnabled`, `rightButtonEnabled`, `optionButtonEnabled`).

```kotlin
@Composable
override fun Content() {
    val vm = viewModel<InputViewModel>()
    val text = vm.text.collectAsState().value
    OutlinedTextField(text, { vm.text.value = it })
    SideEffect { rightButtonEnabled = text.isNotBlank() }
}
```

> **Note:** A value that is read only inside `SideEffect { }` does not trigger recomposition when it changes, because a value received with `by` is read where it is used. Read the value during composition with `collectAsState().value` as above, or also use it in the composition.

## 7. Child dialogs

You can open another dialog or a message box from inside a dialog.

**From a ViewModel:** use `UtComposeTaskViewModel.launchSubTask { }`. The sub task runs as a child of the parent task and ends together with it when the parent task is cancelled.

```kotlin
class InputViewModel : UtComposeTaskViewModel() {
    fun showHelp() {
        launchSubTask {
            showConfirmMessageBox("Help", "Please enter your name.")
        }
    }
}
```

**Waiting for the result:** to wait for a result from the task's coroutine, for example inside `confirmToCompletePositive()`, use `owner.awaitSubTask { }` (the example in section 6).

**Parent visibility:** by default, the parent dialog is hidden while the child is open and shown again when the child closes. Change this with the child's `parentVisibilityOption`.

| parentVisibilityOption | Behavior |
|---|---|
| `HIDE_AND_SHOW` (default) | hide the parent when opening, show it again when closing |
| `NONE` | keep the parent visible |
| `HIDE_AND_SHOW_ON_NEGATIVE` | show it again only when closed with NEGATIVE (e.g. "Discard?" → "No" goes back to the parent) |
| `HIDE_AND_SHOW_ON_POSITIVE` | show it again only when closed with POSITIVE |
| `HIDE_AND_LEAVE_IT` | do not show it again |

## 8. Size and position

| Property | Values |
|---|---|
| `widthOption` | `COMPACT` (fits the content; default), `FULL` (fills the screen), `FIXED(dp)`, `LIMIT(dp)` (fills the screen but not wider than dp) |
| `heightOption` | `COMPACT` (default), `FULL`, `FIXED(dp)`, `LIMIT(dp)`, `AUTO_SCROLL` (fits the content, scrolls if it does not fit) |
| `gravityOption` | `CENTER` (default), `RIGHT_TOP`, `LEFT_TOP`, `CUSTOM` (at `customPosition`) |
| `draggable` | if true, the dialog can be moved by dragging the header |

For long content, set `heightOption = HeightOption.AUTO_SCROLL` or `scrollable = true` so that the frame wraps the content in a scroll. If the content scrolls by itself (e.g. `LazyColumn`), keep `scrollable` false and use `FULL` or `LIMIT` for `heightOption`.

## 9. Progress display

To block the content during a network operation and so on, set `bodyGuardVisible` to true. The content is covered with a translucent layer and cannot be operated (the header and footer are not covered). `centerProgressVisible` shows a progress ring in the center of the cover, and `progressOnTitleBar` shows one to the right of the title.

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

To show more details on the cover, such as how far the work has progressed, override `BodyGuardContent()`.

```kotlin
@Composable
override fun BoxScope.BodyGuardContent() {
    val progress = viewModel<UploadViewModel>().progress.collectAsState().value
    CircularProgressIndicator(Modifier.align(Alignment.Center))
    Text("$progress %", Modifier.align(Alignment.BottomCenter))
}
```

Run long operations in the ViewModel's `viewModelScope`. If you run them in the dialog's `rememberCoroutineScope()`, they are cancelled when the device rotates.

## 10. Message boxes and selection boxes

For confirmations and simple choices, use the provided functions instead of writing a dialog. Call them in a task; they suspend until the user closes them.

```kotlin
UtComposeTask.launch("delete") {
    if (showYesNoMessageBox("Delete", "Delete this file?")) {
        delete()
        showConfirmMessageBox(null, "Deleted.")
    }
}
```

| Function | Returns |
|---|---|
| `showConfirmMessageBox(title, message)` | nothing (OK only) |
| `showOkCancelMessageBox(title, message)` | true for OK |
| `showYesNoMessageBox(title, message)` | true for Yes |
| `showThreeChoicesMessageBox(title, message, positive, neutral, negative)` | `Status` |
| `showSingleSelectionBox(title, items)` | the selected index (-1 if cancelled) |
| `showRadioSelectionBox(title, items, initialSelection)` | the selected index (-1 if cancelled) |
| `showMultiSelectionBox(title, items, initialSelections)` | an array of selection states (empty if cancelled) |

There are also overloads that take string resource IDs for the title and message.

## 11. File pickers and permission requests

File pickers and permission requests can also be called as suspend functions in a task. The result reaches the task even if the Activity is recreated while waiting.

```kotlin
UtComposeTask.launch("export") {
    val uri = createDocument("photo.jpg", "image/jpeg") ?: return@launch
    save(uri)
}

UtComposeTask.launch("scan") {
    if (!requestPermission(Manifest.permission.CAMERA)) {
        showConfirmMessageBox(null, "The camera is not available.")
        return@launch
    }
    // ...
}
```

See the [reference](./reference.md#activityresult) for the available functions. To use any other `ActivityResultContract`, use `launchForResult(contract, input)`.

## 12. Showing a dialog from outside the UI

A task can be started from anywhere. You can ask the user for input in the middle of a network or authentication flow. The dialog is shown on the Activity in front at that time.

```kotlin
suspend fun askPassword(): String? =
    UtComposeTask.awaitResult("password") {
        val vm = createViewModel<PasswordViewModel>()
        if (showDialog(PasswordDialog()).status.ok) vm.password.value else null
    }
```

To show a dialog on a specific Activity, use `showDialogOn<MainActivity>(dialog)`. It waits until that Activity comes to the front.

## 13. Global configuration

Set the defaults for all dialogs with `UtComposeDialogConfig` when the app starts.

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        UtComposeDialogConfig.draggable = true
        UtComposeDialogConfig.defaultGuardColorOfCancellableDialog = UtGuardColor.SCRIM
    }
}
```

See the [reference](./reference.md#utcomposedialogconfig) for all settings.
