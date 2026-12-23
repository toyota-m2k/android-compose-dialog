# android-compose-dialog

Lifecycle-safe dialogs for Jetpack Compose apps.

- Show a dialog from a coroutine and `suspend` until the user closes it: `val r = showDialog(FooDialog())`.
- Dialogs survive Activity recreation (rotation etc.), and can be opened from outside the UI (e.g. a network/auth flow) on whichever Activity is in front.
- Works with any `ComponentActivity` that uses `setContent` — no special base Activity, no Fragments.
- A common dialog frame (title, buttons, sizing, dragging, progress) keeps every dialog in the app consistent; each dialog only writes its content as a `@Composable`.

This is the Compose successor of [android-dialog](https://github.com/toyota-m2k/android-dialog) (View/DialogFragment based), which stays available for View apps.

**Status:** planning. See [doc/plan-ja.md](doc/plan-ja.md) (Japanese).

## License

Apache License 2.0
