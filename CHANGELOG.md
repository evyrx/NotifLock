# Changelog

<!-- release.yml takes the notes from the heading "## <versionName>" exactly. Keep that form:
     no brackets, no date. -->

## 0.2.4

- The status card shows a bell instead of the badge. It swings slowly while the module is active,
  stays quiet while checking and turns into a warning sign when something is wrong. It stays still
  if animations are turned off in Android.
- Fixed: on Android 14 and 15, active notifications were posted again with the wrong flags (not
  silent, and as if from a foreground service) when their channel was pinned or unpinned.
- Fixed: channels of apps installed only in a work profile could not be read.
- Fixed: a failure to read apps or channels now shows an error with Retry instead of an empty list.
- Fixed: a pinned list that cannot be read is no longer overwritten, and a failed save is reported.
- Fixed: the module keeps trying to register its command receiver instead of giving up after three
  attempts.
- Fixed: export could overwrite a backup with an empty list after the app was restarted.
- Fixed: a cancelled notification could be posted again when a channel was pinned or unpinned.
- Fixed: notifications posted to all users could not be pinned.
- Fixed: a double tap could open a page twice, and the custom color was lost on rotation.
- Longer command timeout, a size limit for the pinned list (up to 1000 channels), and no package names or channel ids in
  the log.
- Commands are refused if the permission is no longer owned by NotifLock.
- Fixed: changing the sort or filter scrolled the app list after the app that was on top.
- Fixed: a channel with the id "hint" crashed the channel list, and a quick tap right after changing
  the profile could open the app in the wrong profile.
- Builds from main get their own version code.
- Hook version 6. Reboot once after updating.

## 0.2.3

- Pages open as full-screen layers that slide in over the home screen, which stays where it was.
- The back gesture shrinks and moves only the top page and shows the page below; letting go slides
  it out, backing out springs it back.
- Rows fade in one after another when a list opens, shrink a little while pressed and move to their
  new place when a list is searched, sorted or changed.

## 0.2.2

- The release APK is shrunk and obfuscated with R8.
- The sort menu has rounder corners and sits a little lower.

## 0.2.1

- Smaller status card: "Module active", "Notification pinning is working." and a small "Tap for
  details" line. The title bar no longer has a subtitle.
- The empty home screen shows a bell and "No pinned notifications yet" without a frame.
- Wording: Pin, Pinned channels (Sabitle, Sabitlenen kanallar) everywhere.
- Profiles are named Main profile, Work profile and Profile N.
- The app picker has a search field with a sort and filter button (name, size, recently installed or
  updated, system apps) and profile chips for work profiles and other users. It remembers the sort.
- The app page has a slim top bar with the icon, name and package. Channels load behind
  placeholders, and apps in a work profile show their own icons.
- Hook version 3: app sizes, install dates, the system flag and profile types come from the hook.
  Reboot once after updating.

## 0.2.0

- Rebuilt the app interface with Jetpack Compose and Material 3 Expressive (still one screen).
- Hook version 2: channel names come from the hook, so imported entries show names instead of ids.
  Reboot once after updating.
- The module status is checked separately from commands: a failed toggle no longer turns the whole
  app into "Module not responding". Lists have a timeout and a Retry button.
- Pages survive rotation and use the predictive back gesture; removing protection can be undone.
- The language row opens Android's per-app language screen.
- Rewrote the strings in English and Turkish with one set of terms: module, protection, channel.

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
