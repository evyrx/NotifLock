# NotifLock

A small LSPosed module that stops Android from swiping away or clearing notifications on channels
you explicitly select.

## Why it exists

Starting with Android 14, ongoing notifications can be dismissed with a swipe. Many apps never
repost them until they are started again — and some never do it even then. NotifLock keeps the
channels you choose pinned, without touching any other notification.

## How it works

A hook in `system_server` marks protected notifications as non-dismissible, so SystemUI ignores
swipes, "Clear all" and taps that would close them. The owning app can still update or remove them.

## Requirements

- Root plus LSPosed 2.x or Vector 2.1+ (libxposed API 101+)
- LSPosed scope: **System Framework**
- Android 14 (API 34) or higher

## Installation

1. Download the APK from [Releases](https://github.com/evyrx/NotifLock/releases) or build it.
2. Enable NotifLock in LSPosed and confirm **System Framework** is in scope.
3. Reboot once; the hook loads when `system_server` starts.
4. Open the app and check that the status card says "Module active".

## Usage

1. Tap **Pin** and pick an app. Chips switch between the main profile, a work profile and other
   profiles; the button next to the search field sorts the list and shows or hides system apps.
2. Switch on the notification channels that should stay in the shade.
3. Unpin from the home screen with the close button; Undo is offered.

Settings holds the theme, the language (English or Turkish, set in Android's per-app language
screen), and export/import of the pinned list. The app needs `QUERY_ALL_PACKAGES` to list every
installed app. Only this app can talk to the hook, through a signature permission.

## Troubleshooting

| Status card | What to do |
|---|---|
| Module active | Nothing, pinning is working. |
| Module not responding | Enable NotifLock in LSPosed with System Framework in scope, then reboot. |
| Reboot needed | The loaded module is older than the app. Reboot. |
| Pinning unavailable | `fixNotification` was not found, so pinning is off. Tap the card to see why. |

A failed command (for example a toggle) only shows a message; it does not change the status card.
When reporting a bug, include the text from Details (also under Settings > Details and log).

## Limitations

- The hook depends on `NotificationManagerService.fixNotification`; a ROM that changes it may
  not work.
- If an app sets its own ongoing or no-clear flags, removing protection restores them only on a
  best-effort basis.

## Building

Run `./gradlew assembleDebug` with Java 17+, Android SDK 37 and the bundled Gradle wrapper. The APK
is `app/build/outputs/apk/debug/app-debug.apk`. A release build without the signing key is
unsigned and cannot be installed.

## Project structure

```
app/src/main/
├── java/dev/evyrx/NotifLock/
│   ├── ModuleEntry.java    # entry point
│   ├── SystemHook.java     # hook, commands
│   ├── Protocol.java       # shared constants
│   ├── Reflect.java        # hidden APIs
│   ├── MainActivity.kt     # app entry
│   ├── AppViewModel.kt     # state, commands
│   ├── HookClient.kt       # talks to the hook
│   └── *Screen.kt, Theme, Components
├── resources/META-INF/xposed/
└── res/
```

## License

GPL-3.0. See [LICENSE](LICENSE).
