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

1. Tap **Protect** and pick an app.
2. Switch on the notification channels that should stay in the shade.

Settings holds the theme, the language (English or Turkish), and export/import of the protected
list. The app needs `QUERY_ALL_PACKAGES` to list every installed app. Only this app can talk to
the hook, through a signature permission.

## Troubleshooting

| Status card | What to do |
|---|---|
| Module active | Nothing, the hook is loaded. |
| Module not responding | Enable NotifLock in LSPosed with System Framework in scope, then reboot. |
| Reboot needed | The loaded hook is older than the app. Reboot. |
| Hook not installed | `fixNotification` was not found, so protection is off. See Settings > Hooks and log. |

When reporting a bug, include the relevant lines from Settings > Hooks and log.

## Limitations

- The hook depends on `NotificationManagerService.fixNotification`; a ROM that changes it may
  not work.
- If an app sets its own ongoing or no-clear flags, removing protection restores them only on a
  best-effort basis.

## Building

Run `./gradlew assembleDebug` with Java 17+, Android SDK 35 and the bundled Gradle wrapper. The APK
is `app/build/outputs/apk/debug/app-debug.apk`. A release build without the signing key is
unsigned and cannot be installed.

## Project structure

```
app/src/main/
├── java/dev/evyrx/NotifLock/
│   ├── ModuleEntry.java   # entry point
│   ├── SystemHook.java    # hook, commands
│   ├── Protocol.java      # shared constants
│   ├── Reflect.java       # hidden APIs
│   ├── MainActivity.java  # app UI
│   └── Ui, Icons, Theme, Language
├── resources/META-INF/xposed/
└── res/
```

## License

GPL-3.0. See [LICENSE](LICENSE).
