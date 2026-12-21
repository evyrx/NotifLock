# Changelog

## 0.1.0

Initial release.

- Keeps the notifications of chosen channels from being swiped away or cleared.
- One hook: `NotificationManagerService.fixNotification` (hook version 1).
- Protection is per channel (user, package and channel id).
- The app can still update or remove its own notification.
- Single-screen Material 3 Expressive interface: system/light/dark/pure black themes, Material You or seed
  color, language choice, protected list export/import, hook log.
- English and Turkish.
- Requires Android 14+ and LSPosed 2.x or Vector 2.1+ (libxposed API 101+).
