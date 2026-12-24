# Reference

<div align="right">
EN | <a href="./reference-ja.md">JA</a>
</div>

Everything is in the package `io.github.toyota32k.compose.dialog`.

- [UtComposeDialogHost](#utcomposedialoghost)
- [UtComposeTask](#utcomposetask)
- [UtComposeTaskViewModel](#utcomposetaskviewmodel)
- [UtComposeTaskManager](#utcomposetaskmanager)
- [UtComposeDialog](#utcomposedialog)
- [UtComposeDialogConfig](#utcomposedialogconfig)
- [UtGuardColor](#utguardcolor)
- [Message boxes and selection boxes](#message-boxes-and-selection-boxes)
- [ActivityResult](#activityresult)
- [Exceptions](#exceptions)

## UtComposeDialogHost

```kotlin
@Composable
fun UtComposeDialogHost(modifier: Modifier = Modifier, content: @Composable () -> Unit)
```

The host that draws dialogs. Place it inside the Activity's `setContent` so that it wraps the whole screen. The Activity must be a `ComponentActivity`.

- Each time the screen becomes RESUMED, the host registers itself as the "front host"; it is removed when the screen is destroyed.
- Only the front host handles requests from tasks (dialogs and ActivityResult). The result of an ActivityResult request, however, is always received by the host that launched it, even if another host has come to the front.
- Place it inside your theme (`MaterialTheme`). The frame colors are taken from the theme.

## UtComposeTask

A unit of user operation, from opening a dialog until the result is decided. It runs on a coroutine that is not affected by Activity recreation. Each task has its own ViewModelStore.

### Starting a task

```kotlin
// in the companion object of UtComposeTask
fun launch(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> Unit): Job
suspend fun <T> awaitResult(name: String, allowSequential: Boolean = false, block: suspend UtComposeTask.() -> T): T
```

| Function | Description |
|---|---|
| `launch` | Starts a task and returns immediately. Can be called from any thread. If a task with the same name is running and `allowSequential` is false, it does nothing and returns the running task's `Job`; if true, it waits for that task to finish and then starts. Exceptions in the task are logged and dropped (the app does not crash) |
| `awaitResult` | Starts a task, waits for it to finish and returns the value of the block. Throws `UtTaskBusyException` if a task with the same name is running and `allowSequential` is false. Exceptions in the task are thrown to the caller. The task continues even if the waiting side is cancelled |

### Properties

| Property | Description |
|---|---|
| `name: String` | The task name. A sub task is named `parentName#n` |
| `parent: UtComposeTask?` | The parent task (for a sub task) |
| `job: Job` | The task's Job. Cancelling it also ends the shown dialogs and sub tasks |

### Functions

| Function | Description |
|---|---|
| `createViewModel<T>(): T` | Gets a ViewModel from the task's ViewModelStore (creates it if needed). Inside a dialog's `Content()`, the standard `viewModel<T>()` returns the same one |
| `suspend showDialog(dialog, target = { true }): D` | Shows the dialog, waits until it is closed and returns it. `target` selects which Activity to show it on; it waits until the front host matches |
| `suspend showDialogOn<A>(dialog): D` | Waits until an Activity of the given class is in front, then shows the dialog |
| `launchSubTask(block): Job` | Starts a sub task without waiting. The sub task runs as a child of this task and ends together with it when this task is cancelled. This task does not complete until its sub tasks finish |
| `suspend awaitSubTask(block): T` | Runs a sub task, waits for it and returns its result. Call it from the task's coroutine (including `confirmToCompletePositive` etc.) |
| `suspend launchForResult(contract, input, target = { true }): O` | Opens another screen with an `ActivityResultContract` and waits for the result. Even if the Activity is recreated while waiting, the host of the new Activity receives the result |

## UtComposeTaskViewModel

```kotlin
open class UtComposeTaskViewModel : ViewModel()
```

Base class for ViewModels bound to a task. When created by the task's `createViewModel()` or by `viewModel()` inside a dialog, `task` is set.

| Member | Description |
|---|---|
| `task: UtComposeTask` | The task that owns this ViewModel |
| `launchSubTask(block): Job` | Starts a sub task. Use it to open a message box or another dialog from a dialog's button etc. |

## UtComposeTaskManager

The object that manages tasks and hosts. Usually you do not use it directly.

| Member | Description |
|---|---|
| `application: Application?` | Set when the first host is registered |
| `isRunning(name): Boolean` | Whether a task with that name is running |
| `cancel(name)` | Cancels a running task. Its shown dialogs are closed |

## UtComposeDialog

The base class of dialogs. Configure it in `init` and write the content in `Content()`. Properties marked ★ are reflected on screen when changed while the dialog is shown; set the others before showing (e.g. in `init`). The dialog object is reused across Activity recreation, so values do not need to be saved.

### Frame

| Property | Default | Description |
|---|---|---|
| `title: String` ★ | `""` | The title. A long title shrinks to fit on one line |
| `leftButtonType: ButtonType?` ★ | null | The left footer button |
| `rightButtonType: ButtonType?` ★ | null | The right footer button |
| `optionButtonType: ButtonType?` ★ | null | The button at the left end of the footer. Calls `onOptionButtonTapped()` |
| `optionButtonWithAccent` | false | Shows the option button with an outline |
| `leftButtonEnabled` / `rightButtonEnabled` / `optionButtonEnabled` ★ | true | Enables or disables the buttons |
| `noHeader` / `noFooter` | false | Hides the header / footer |
| `useCompactCloseButton` | false | Shows a close button (×) at the right end of the header. Calls `onNegative()` |
| `invisibleBuiltInButton` | true | Keeps the space of a missing left/right button (false closes the gap) |

`ButtonType` holds the button label and whether pressing it is positive (`onPositive()`) or negative (`onNegative()`).

| ButtonType | Label | Kind |
|---|---|---|
| `OK` / `DONE` / `CLOSE` / `YES` / `POSITIVE_BACK` | OK / Done / Close / Yes / Back | positive |
| `CANCEL` / `NO` / `BACK` / `NEGATIVE_CLOSE` | Cancel / No / Back / Close | negative |
| `ButtonType.custom(label, positive)` / `custom(@StringRes labelId, positive)` | any | as given |

### Behavior

| Property | Default | Description |
|---|---|---|
| `cancellable` ★ | true | Whether tapping the background or the back key closes the dialog |
| `positiveCancellable` | false | Treat closing by the background or the back key as POSITIVE |
| `displayMode` | `OVERLAY` | `OVERLAY`: drawn over the Activity's screen. `WINDOW`: drawn in a separate window (Compose `Dialog`). Dialogs opened above a WINDOW dialog are drawn as WINDOW automatically |
| `draggable` | false | The dialog can be moved by dragging the header |
| `clipVerticalOnDrag` / `clipHorizontalOnDrag` | true | Keep the dialog on screen while dragging. If false, it may go off the bottom leaving 50dp, or off the sides by half its width |
| `animationEffect` | true | Fade in and out |
| `parentVisibilityOption` | `HIDE_AND_SHOW` | What to do with the parent when opened as a child (`NONE` / `HIDE_AND_SHOW` / `HIDE_AND_SHOW_ON_NEGATIVE` / `HIDE_AND_SHOW_ON_POSITIVE` / `HIDE_AND_LEAVE_IT`) |
| `keyboardAdjust` | `RESIZE` | `RESIZE`: shrink the area for the dialog by the keyboard. `PAN`: keep the size and move the dialog so that its bottom is above the keyboard. `NONE`: do nothing |
| `windowInsets: @Composable () -> WindowInsets` | `safeDrawing` | Parts excluded from the area for the dialog |

(The defaults of `displayMode`, `draggable`, `animationEffect` and `keyboardAdjust` come from `UtComposeDialogConfig`.)

### Size and position

| Property | Default | Description |
|---|---|---|
| `widthOption` | `COMPACT` | `COMPACT`: fits the content (minimum `UtComposeDialogConfig.compactMinWidth`; widens to fit the title and buttons if they are wider; fills the screen if the content uses `fillMaxWidth`). `FULL`: fills the screen. `FIXED(dp)`: fixed. `LIMIT(dp)`: fills the screen but not wider than dp |
| `heightOption` | `COMPACT` | `COMPACT`, `FULL`, `FIXED(dp)`, `LIMIT(dp)`, `AUTO_SCROLL` (fits the content, scrolls if it does not fit) |
| `gravityOption` | `CENTER` | `CENTER`, `RIGHT_TOP`, `LEFT_TOP`, `CUSTOM` |
| `customPosition: DpOffset` | 0,0 | Position for `CUSTOM` (top-left of the dialog, from the top-left of the area) |
| `scrollable` | false | The frame wraps the content in a vertical scroll. Always on with `AUTO_SCROLL` |
| `bodyPadding: PaddingValues?` | null | Padding around the content. null uses `UtComposeDialogConfig.bodyPadding` (whose default is 8dp on phones and 12dp on tablets) |
| `noDialogMargin` | false | No margin between the screen edges and the dialog |

"Fills the screen" means the area excluding `windowInsets` and the screen-edge margin (`UtComposeDialogConfig.dialogMarginOnPortrait` / `dialogMarginOnLandscape`). Sizes apply to the whole frame, including the header and footer.

### Background and progress

| Property | Default | Description |
|---|---|---|
| `guardColor: UtGuardColor?` | null | Background color. null uses `UtComposeDialogConfig.defaultGuardColorOfCancellableDialog` if `cancellable`, otherwise `defaultGuardColor` |
| `bodyGuardColor: UtGuardColor?` | null | Color of the content cover. null uses `UtComposeDialogConfig.defaultBodyGuardColor` |
| `bodyGuardVisible` ★ | false | Covers the content so that it cannot be operated (the header and footer are not covered) |
| `centerProgressVisible` ★ | false | Shows a progress ring in the center of the cover (visible only when `bodyGuardVisible` is true) |
| `progressOnTitleBar` ★ | false | Shows a small progress ring to the right of the title |

### Result

| Member | Description |
|---|---|
| `status: Status` | `UNKNOWN` (shown), `POSITIVE`, `NEGATIVE`, `NEUTRAL`. Aliases: `ok`, `yes`, `positive`, `cancel`, `no`, `negative`, `neutral`, `finished` |
| `owner: UtComposeTask` | The task showing this dialog |
| `complete(status)` | Sets the result and closes the dialog, without confirmation (`confirmToComplete…`) |
| `onPositive()` | Called by a positive button. Closes with POSITIVE if `confirmToCompletePositive()` returns true |
| `onNegative()` | Called by a negative button, the close button, tapping the background or the back key. Closes with NEGATIVE if `confirmToCompleteNegative()` returns true |

### To override

| Member | Description |
|---|---|
| `@Composable Content()` | The content (required). `viewModel<T>()` inside it returns the task's ViewModel |
| `suspend confirmToCompletePositive(): Boolean` | Whether the dialog may close with POSITIVE. false keeps it open |
| `suspend confirmToCompleteNegative(): Boolean` | Whether the dialog may close with NEGATIVE |
| `onOptionButtonTapped()` | Called when the option button is pressed. By default closes with NEUTRAL |
| `onKeyEvent(event: KeyEvent): Boolean` | Called when a key is pressed. Return true if handled |
| `@Composable Header()` / `Footer()` | Replace the header / footer. The defaults can be drawn with `UtDialogFrameDefaults.Header(this)` / `Footer(this)` |
| `@Composable BoxScope.BodyGuardContent()` | What to draw on the content cover. By default a progress ring when `centerProgressVisible` |

## UtComposeDialogConfig

Defaults for all dialogs. Set them when the app starts. A dialog uses the values at the time it is created.

| Property | Default | Description |
|---|---|---|
| `animationEffect` | true | Fade in and out |
| `fadeInDuration` / `fadeOutDuration` | 300 / 400 | Fade durations (ms) |
| `draggable` | false | Whether dialogs can be dragged |
| `displayMode` | `OVERLAY` | Display mode |
| `keyboardAdjust` | `RESIZE` | Keyboard handling |
| `defaultGuardColor` | `THEME_DIM` | Background of dialogs that are not cancellable |
| `defaultGuardColorOfCancellableDialog` | `TRANSPARENT` | Background of cancellable dialogs |
| `defaultBodyGuardColor` | `THEME_SEE_THROUGH` | Color of the content cover |
| `dialogMarginOnPortrait` | 20, 40, 20, 40 dp | Margin from the screen edges (portrait). null for none |
| `dialogMarginOnLandscape` | 40, 20, 40, 20 dp | Margin from the screen edges (landscape) |
| `compactMinWidth` | 280dp | Minimum width for `WidthOption.COMPACT` |
| `bodyPadding: PaddingValues?` | null | Padding around the content. null means 8dp on phones and 12dp on tablets (smallest width 600dp or more) |
| `frameShape` | rounded 12dp | Shape of the frame |
| `frameTonalElevation` / `frameShadowElevation` | 6dp / 8dp | Elevation of the frame |

## UtGuardColor

The color of the background or of the content cover: either a fixed color or a color taken from the theme (`MaterialTheme.colorScheme`).

| Value | Color |
|---|---|
| `TRANSPARENT` | transparent |
| `DIM` | black (about 69%) |
| `SEE_THROUGH` | white (about 69%) |
| `SOLID_GRAY` | gray |
| `SCRIM` | black (32%, the Material standard) |
| `THEME_DIM` | the theme's `onSurface` (about 69%) |
| `THEME_SEE_THROUGH` | the theme's `surface` (about 69%) |
| `custom(color)` | any color |
| `theme(alpha) { it.xxx }` | any theme color |

## Message boxes and selection boxes

Extension functions of `UtComposeTask`. They suspend until the user closes them. If the title is null, no header is shown. There are also overloads that take `@StringRes` IDs (0 means null).

| Function | Returns |
|---|---|
| `showConfirmMessageBox(title, message, okLabel = null, cancellable = true)` | nothing. Closing by the background is the same as OK |
| `showOkCancelMessageBox(title, message, okLabel = null, cancelLabel = null, cancellable = true)` | true for OK |
| `showYesNoMessageBox(title, message, yesLabel = null, noLabel = null, cancellable = false)` | true for Yes |
| `showThreeChoicesMessageBox(title, message, positiveLabel, neutralLabel, negativeLabel, cancellable = false)` | `Status` (NEUTRAL is the left-end button) |
| `showSingleSelectionBox(title, items, cancellable = false)` | the selected index. Tapping an item closes the box. -1 if cancelled |
| `showRadioSelectionBox(title, items, initialSelection, okLabel = null, cancelLabel = "", cancellable = true)` | the index selected with OK. -1 if cancelled |
| `showMultiSelectionBox(title, items, initialSelections, okLabel = null, cancelLabel = "", cancellable = true)` | an array of selection states. Empty if cancelled |

- A null label means the standard text (OK, Cancel, …).
- For the radio and multi selection boxes, a `cancelLabel` of `""` means the standard "Cancel", and null means no cancel button.
- `items` accepts both `List<String>` and `Array<String>`.
- The classes are `UtComposeMessageBox`, `UtComposeSingleSelectionBox`, `UtComposeRadioSelectionBox` and `UtComposeMultiSelectionBox`.

## ActivityResult

Extension functions of `UtComposeTask`. Nothing has to be registered in the Activity. The result is received even if the Activity is recreated while waiting.

| Function | Contract | Returns (when cancelled) |
|---|---|---|
| `openDocument(vararg mimeTypes)` | `OpenDocument` | `Uri?` (null) |
| `openMultipleDocuments(vararg mimeTypes)` | `OpenMultipleDocuments` | `List<Uri>` (empty) |
| `getContent(mimeType = "*/*")` | `GetContent` | `Uri?` (null) |
| `getMultipleContents(mimeType = "*/*")` | `GetMultipleContents` | `List<Uri>` (empty) |
| `createDocument(initialFileName, mimeType = null)` | `CreateDocument` | `Uri?` (null) |
| `openDocumentTree(initialUri = null)` | `OpenDocumentTree` | `Uri?` (null) |
| `pickVisualMedia(mediaType = ImageAndVideo)` / `pickImage()` / `pickVideo()` | `PickVisualMedia` | `Uri?` (null) |
| `pickMultipleVisualMedia(mediaType = ImageAndVideo, maxItems = null)` | `PickMultipleVisualMedia` | `List<Uri>` (empty) |
| `requestPermission(permission)` | `RequestPermission` | true if granted |
| `requestPermissions { … }` | `RequestMultiplePermissions` | true if all required permissions are granted |

- If `mimeTypes` is omitted, all types can be selected.
- `requestPermission` returns true without showing anything if the permission is already granted.
- In the `requestPermissions` block, add permissions with `add(permission, required = true)`, `addIf(condition, permission, required = true)` or `add({ permissionOrNull }, required = true)`. Permissions already granted are not requested. If nothing needs to be requested, it returns true without showing anything.
- `isPermissionGranted(context, permission)` tells whether a permission is granted.
- Other contracts can be used with `launchForResult(contract, input)`.
- The screen you open may have its own `UtComposeDialogHost`. The host of the Activity that launched it receives the result.
- A request is launched while the screen of the front host is RESUMED. If you call it in an Activity's `onCreate`, it waits until that screen comes to the front (it is not launched from the calling screen).

## Exceptions

| Exception | Thrown when |
|---|---|
| `UtTaskBusyException` | `awaitResult` is called while a task with the same name is running |
| `UtActivityResultLostException` | the Activity that should receive an ActivityResult finished (not recreated) |
