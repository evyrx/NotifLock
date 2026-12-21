# NotifLock

A small LSPosed module that stops Android from swiping away or clearing notifications on channels
you explicitly select.

## Why it exists

Starting with Android 14, ongoing notifications can be dismissed with a swipe. Many apps never
repost them until they are started again — and some never do it even then. NotifLock keeps the
channels you choose pinned, without touching any other notification.

## How it works

A hook in `system_server` marks protected notifications as non-dismissible, so SystemUI ignores
swipes and "Clear all". The owning app can still update or remove them.

## Requirements

- Root plus LSPosed 2.x or Vector 2.1+ (libxposed API 101+)
- LSPosed scope: **System Framework**
- Android 14 (API 34) or higher

## Installation

1. Build or download the APK.
2. Enable NotifLock in LSPosed and confirm **System Framework** is in scope.
3. Reboot once; the hook loads when `system_server` starts.
4. Open the app and check that the status card says "Module active".

## Building

Run `./gradlew assembleDebug` with Java 17+ (Gradle 9.6.0).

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
