# android-compose-dialog - Dialog Library for Jetpack Compose

<div align="right">
EN | <a href="./README-ja.md">JA</a>
</div>

[![](https://jitpack.io/v/toyota-m2k/android-compose-dialog.svg)](https://jitpack.io/#toyota-m2k/android-compose-dialog)

## The Problem This Library Solves

"From opening a dialog until the user decides" is semantically one continuous operation. On Android, however, simply rotating the device or switching to another app in the middle of it recreates the Activity, and naively written code loses the result or crashes.

Compose's `if (show) Dialog { … }` treats a dialog as part of the screen state, so writing a flow like "open, wait for the answer, then continue" means assembling state and callbacks for every screen.

With this library you can write:

```kotlin
UtComposeTask.launch("rename") {
    val vm = createViewModel<RenameViewModel>()
    if (showDialog(RenameDialog()).status.ok) {
        repository.rename(vm.name.value)
    }
}
```

`showDialog` suspends until the user closes the dialog, and returns the correct result even if the device is rotated or the user comes back from another app in the meantime.

## Features

- **Show a dialog with a suspend function and receive its result.** Message boxes (`showYesNoMessageBox` etc.), selection boxes, file pickers (`openDocument` etc.) and permission requests (`requestPermission`) work the same way.
- **Immune to Activity recreation.** The state of the dialog content is kept in the task's ViewModel and in `rememberSaveable`.
- **Can be shown from outside the UI.** A network or authentication flow can show a dialog on whichever Activity is in front at the time.
- **Any `ComponentActivity` works.** No special base class and no Fragments. Just put `UtComposeDialogHost { }` inside `setContent`.
- **A common dialog frame.** The title, buttons, size, position, dragging and progress display are handled by a shared frame; each dialog only writes its content (`@Composable fun Content()`). The dialogs in your app look consistent without extra effort.
- **Child dialogs.** From inside a dialog you can open a confirmation message box or another dialog and wait for its result.

For View-based apps, the predecessor [android-dialog](https://github.com/toyota-m2k/android-dialog) (DialogFragment based) is still available. The two libraries can coexist in the same app.

## Installation

In settings.gradle.kts, add the maven repository https://jitpack.io.

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

Add the dependency to your module's build.gradle.kts. Replace Tag with a [release](https://github.com/toyota-m2k/android-compose-dialog/releases) version (e.g. `0.1.0`).

```kotlin
dependencies {
    implementation("com.github.toyota-m2k:android-compose-dialog:Tag")
}
```

Requirements: minSdk 26 or higher, Jetpack Compose (Material 3).

## Quick Start

### 1. Place the host

In your Activity's `setContent`, wrap the whole screen with `UtComposeDialogHost`.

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

### 2. Write a dialog

Extend `UtComposeDialog`, configure the frame in `init`, and write the content in `Content()`.

```kotlin
class RenameViewModel : UtComposeTaskViewModel() {
    val name = MutableStateFlow("")
}

class RenameDialog : UtComposeDialog() {
    init {
        title = "Rename"
        leftButtonType = ButtonType.CANCEL
        rightButtonType = ButtonType.OK
        widthOption = WidthOption.LIMIT(400)
    }

    @Composable
    override fun Content() {
        val vm = viewModel<RenameViewModel>()   // returns the ViewModel created by the task
        val name by vm.name.collectAsState()
        OutlinedTextField(name, { vm.name.value = it }, modifier = Modifier.fillMaxWidth())
    }
}
```

### 3. Show it from a task

```kotlin
Button(onClick = {
    UtComposeTask.launch("rename") {
        val vm = createViewModel<RenameViewModel>()
        if (showDialog(RenameDialog()).status.ok) {
            // use vm.name.value
        }
    }
}) { Text("Rename") }
```

## Documentation

| Document | Contents |
|---|---|
| [Tutorial](./doc/tutorial.md) | Step by step: placing the host, dialogs, ViewModels, confirmation, child dialogs, progress display, message boxes and file pickers |
| [Reference](./doc/reference.md) | Tasks, the host, dialog properties, global configuration, message boxes and ActivityResult functions |
| [Migrating from android-dialog](./doc/migration.md) | Correspondence with android-dialog (UtDialog) and how to migrate |

## Sample

The [sample module](./sample) contains examples of the main features.

## License

Apache License 2.0
