# Changelog

<!-- release.yml takes the notes from the heading "## <versionName>" exactly. Keep that form:
     no brackets, no date. -->

## 0.2.0

- Rebuilt the app interface with Jetpack Compose and Material 3 Expressive (still one screen).
- Hook version 3: channel names, app sizes, install dates and profile types come from the hook, so
  imported entries show names instead of ids. Reboot once after updating.
- The module status is checked separately from commands: a failed toggle no longer turns the whole
  app into "Module not responding". Lists have a timeout and a Retry button.
- Pages survive rotation and use the predictive back gesture; removing protection can be undone.
- The app picker has a search field with a sort and filter button (name, size, recently installed or
  updated, system apps) and profile chips for work profiles and other users. It remembers the sort.
- Profiles are named Main profile, Work profile and Profile N; pages open with a shorter, steadier
  transition and the app page has a slim top bar.
- The language row opens Android's per-app language screen.
- Rewrote the strings in English and Turkish with one set of terms: module, pin, channel.

## 0.1.0

Initial release.

- Keeps the notifications of chosen channels from being swiped away, cleared or closed by a tap.
- One hook: `NotificationManagerService.fixNotification` (hook version 1).
- Protection is per channel (user, package and channel id).
- The app can still update or remove its own notification.
- Single-screen Material 3 style interface: system/light/dark/pure black themes, Material You or seed
  color, language choice, protected list export/import, hook log.
- English and Turkish.
- Requires Android 14+ and LSPosed 2.x or Vector 2.1+ (libxposed API 101+).
