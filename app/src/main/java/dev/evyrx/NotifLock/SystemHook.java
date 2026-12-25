package dev.evyrx.NotifLock;

import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.AtomicFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The part of the module that runs inside system_server (LSPosed scope: System Framework).
 *
 * One hook: the end of NotificationManagerService.fixNotification. It runs for every posted or
 * updated notification. When the notification's channel is on the protected list, the hook marks
 * the notification as ongoing and sets FLAG_NO_DISMISS, the flag Android 14+ uses for media and
 * call notifications. SystemUI then refuses to swipe it away and "Clear all" skips it. Everything
 * else is left alone, so the app can still update or remove its own notification.
 *
 * The protected list is kept in memory and in /data/system, and is changed through a small
 * command receiver that only this app (same signature) can reach. The receiver is registered
 * lazily from the first hooked call, so no other hook is needed.
 */
final class SystemHook {
    private SystemHook() {}

    /** The framework connection that installs hooks and writes to its log. */
    interface Host {
        /** Runs the callback after the method returns normally; installation failures throw. */
        void hookAfter(Method method, AfterCall callback) throws Throwable;

        void log(String message);

        /** Framework name, version and API, for the diagnostics screen. */
        String framework();
    }

    interface AfterCall {
        void after(Object self, Object[] args) throws Throwable;
    }

    private static final String NMS_CLASS =
            "com.android.server.notification.NotificationManagerService";

    // Notification.FLAG_NO_DISMISS is hidden; its value has been 0x2000 since Android 14.
    private static final int FLAG_NO_DISMISS = 0x00002000;
    private static final String APP_PACKAGE = "dev.evyrx.NotifLock";
    private static final int PER_USER_RANGE = 100000;
    private static final int MAX_LOG_LINES = 100;
    /** How many original flag sets are remembered, so unprotecting can restore them. */
    private static final int MAX_REMEMBERED = 200;
    /** The first attempts to register the receiver run at once, later ones only this often. */
    private static final int QUICK_RECEIVER_ATTEMPTS = 3;
    private static final long RECEIVER_RETRY_MS = 10_000;
    private static final int RESULT_OK = 1;
    private static final int RESULT_ERROR = 2;

    private static final File PROTECTED_FILE =
            new File("/data/system/notiflock_protected.txt");

    private static volatile Host host;
    private static volatile Object nms;
    private static volatile String hookSummary = "";
    private static volatile boolean hookActive;
    /** Names of protected channels, learned whenever the app's channels are read. Bounded by the list. */
    private static final Map<String, String> channelNameCache = new ConcurrentHashMap<>();
    private static volatile boolean receiverRegistered;
    private static int receiverAttempts;
    private static volatile long nextReceiverAttempt;

    /** Immutable snapshot; the hook reads it without locking. Writers hold LOCK. */
    private static volatile Set<String> protectedEntries = Collections.emptySet();
    private static final Object LOCK = new Object();
    /** True while the saved list exists but could not be read; it must not be overwritten then. Guarded by LOCK. */
    private static boolean listUnreadable;

    /** True while this module re-posts a notification, so the hook keeps the remembered flags. */
    private static final ThreadLocal<Boolean> SELF_POST = new ThreadLocal<>();
    private static final Map<String, Integer> originalFlags =
            new LinkedHashMap<String, Integer>(64, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                    return size() > MAX_REMEMBERED;
                }
            };

    private static Method enqueueMethod;
    private static int enqueueShape;

    /** Indices of tag (String), id (int) and user/uid (int) in fixNotification's parameter list.
     *  Detected at hook time from the method signature; -1 means not found. */
    private static int tagIndex = -1, idIndex = -1, userIndex = -1;

    private static final LinkedList<String> logLines = new LinkedList<>();

    // ------------------------------------------------------------------ installation

    /** Called once when system_server starts. */
    static void install(ClassLoader loader, Host h) {
        host = h;
        log("Loaded into system_server, hook version " + Protocol.HOOK_VERSION + ", " + h.framework());
        loadProtected();
        StringBuilder summary = new StringBuilder("Framework: ").append(h.framework());
        int hooked = 0;
        try {
            Class<?> nmsClass = Class.forName(NMS_CLASS, false, loader);
            for (Method m : nmsClass.getDeclaredMethods()) {
                if (!m.getName().equals("fixNotification")) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length < 4 || p[0] != Notification.class || p[1] != String.class) continue;
                // Detect tag (String), id (int) and user/uid (int) positions from the
                // actual signature so the hook does not break when Android reorders them.
                int ti = -1, ii = -1, ui = -1;
                for (int i = 2; i < p.length; i++) {
                    if (p[i] == String.class && ti < 0) ti = i;
                    else if (p[i] == int.class && ii < 0) ii = i;
                    else if (p[i] == int.class && ui < 0) ui = i;
                }
                tagIndex = ti;
                idIndex = ii;
                userIndex = ui;
                try {
                    h.hookAfter(m, SystemHook::onFixNotification);
                    hooked++;
                } catch (Throwable t) {
                    log("fixNotification hook failed: " + t);
                }
            }
        } catch (Throwable t) {
            log("NotificationManagerService not found: " + t);
        }
        summary.append('\n').append(hooked > 0 ? "✓ " : "✗ ").append("fixNotification");
        if (hooked > 1) summary.append(" (").append(hooked).append(" methods)");
        hookSummary = summary.toString();
        hookActive = hooked > 0;
        if (hooked == 0) log("fixNotification was not found; protection is inactive");
    }

    // ------------------------------------------------------------------ the hook

    private static void onFixNotification(Object self, Object[] a) {
        if (!receiverRegistered && SystemClock.elapsedRealtime() >= nextReceiverAttempt) registerReceiver(self);
        Set<String> entries = protectedEntries;
        if (entries.isEmpty()) return;
        if (!(a[0] instanceof Notification) || !(a[1] instanceof String)) return;
        Notification n = (Notification) a[0];
        String channel = n.getChannelId();
        if (channel == null) return;
        String packageName = (String) a[1];
        int user = userOf(a);
        if (!entries.contains(Protocol.entry(user, packageName, channel))) return;

        String tag = tagIndex >= 0 && a.length > tagIndex && a[tagIndex] instanceof String
                ? (String) a[tagIndex] : null;
        int id = idIndex >= 0 && a.length > idIndex && a[idIndex] instanceof Integer
                ? (Integer) a[idIndex] : 0;
        remember(notificationKey(user, packageName, tag, id), n.flags);
        n.flags |= Notification.FLAG_ONGOING_EVENT | Notification.FLAG_NO_CLEAR | FLAG_NO_DISMISS;
        n.flags &= ~Notification.FLAG_AUTO_CANCEL;
    }

    /** The user/uid argument of fixNotification; values that look like a uid are reduced to user id. */
    private static int userOf(Object[] a) {
        if (userIndex >= 0 && a.length > userIndex && a[userIndex] instanceof Integer) {
            int v = (Integer) a[userIndex];
            // -1 (all users) is matched against the main user, where its channels are listed.
            if (v < 0) return 0;
            return v >= PER_USER_RANGE ? v / PER_USER_RANGE : v;
        }
        return 0;
    }

    private static String notificationKey(int user, String packageName, String tag, int id) {
        return user + "|" + packageName + "|" + tag + "|" + id;
    }

    private static void remember(String key, int flags) {
        synchronized (originalFlags) {
            if (Boolean.TRUE.equals(SELF_POST.get()) && originalFlags.containsKey(key)) return;
            originalFlags.put(key, flags);
        }
    }

    // ------------------------------------------------------------------ command receiver

    private static synchronized void registerReceiver(Object service) {
        if (receiverRegistered || SystemClock.elapsedRealtime() < nextReceiverAttempt) return;
        receiverAttempts++;
        nms = service;
        HandlerThread thread = null;
        try {
            Context context = (Context) Reflect.call(service, "getContext");
            thread = new HandlerThread("NotifLock");
            thread.start();
            IntentFilter filter = new IntentFilter();
            filter.addAction(Protocol.CMD_STATUS);
            filter.addAction(Protocol.CMD_APPS);
            filter.addAction(Protocol.CMD_CHANNELS);
            filter.addAction(Protocol.CMD_PROTECT);
            filter.addAction(Protocol.CMD_UNPROTECT);
            filter.addAction(Protocol.CMD_IMPORT);
            context.registerReceiver(new CommandReceiver(), filter, Protocol.PERMISSION,
                    new Handler(thread.getLooper()), Context.RECEIVER_EXPORTED);
            receiverRegistered = true;
            log("Command receiver registered");
        } catch (Throwable t) {
            if (thread != null) thread.quitSafely();
            if (receiverAttempts >= QUICK_RECEIVER_ATTEMPTS) {
                nextReceiverAttempt = SystemClock.elapsedRealtime() + RECEIVER_RETRY_MS;
            }
            // Later attempts stay quiet so they do not push everything else out of the log.
            if (receiverAttempts <= QUICK_RECEIVER_ATTEMPTS) {
                log("Could not register the command receiver (attempt " + receiverAttempts + "): " + t);
            }
        }
    }

    private static final class CommandReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String command = intent.getAction();
            if (command == null) return;
            try {
                // After an uninstall, another app could define the permission name for itself.
                if (!ownsPermission(context)) throw new SecurityException("permission not owned by NotifLock");
                Bundle extra = new Bundle();
                String data = null;
                switch (command) {
                    case Protocol.CMD_PROTECT:
                    case Protocol.CMD_UNPROTECT: {
                        String entry = entryFrom(intent);
                        if (entry != null) {
                            List<String> one = Collections.singletonList(entry);
                            boolean protect = Protocol.CMD_PROTECT.equals(command);
                            apply(protect ? one : Collections.<String>emptyList(),
                                    protect ? Collections.<String>emptyList() : one);
                        }
                        break;
                    }
                    case Protocol.CMD_IMPORT:
                        data = importEntries(intent.getStringArrayExtra(Protocol.EXTRA_ADD));
                        break;
                    case Protocol.CMD_APPS:
                        extra.putStringArray(Protocol.REPLY_APPS,
                                appList(context, intent.getIntExtra(Protocol.EXTRA_USER, 0)));
                        break;
                    case Protocol.CMD_CHANNELS:
                        extra.putStringArray(Protocol.REPLY_CHANNELS,
                                channelList(intent.getIntExtra(Protocol.EXTRA_USER, 0),
                                        intent.getStringExtra(Protocol.EXTRA_PACKAGE), false));
                        break;
                    default:
                        break;
                }
                Bundle reply = state();
                reply.putAll(extra);
                setResultExtras(reply);
                if (data != null) setResultData(data);
                setResultCode(RESULT_OK);
            } catch (Throwable t) {
                log("Command " + command + " failed: " + t);
                setResultData(String.valueOf(t));
                setResultCode(RESULT_ERROR);
            }
        }
    }

    private static boolean ownsPermission(Context context) throws PackageManager.NameNotFoundException {
        return APP_PACKAGE.equals(
                context.getPackageManager().getPermissionInfo(Protocol.PERMISSION, 0).packageName);
    }

    private static String entryFrom(Intent intent) {
        String packageName = intent.getStringExtra(Protocol.EXTRA_PACKAGE);
        String channel = intent.getStringExtra(Protocol.EXTRA_CHANNEL);
        if (packageName == null || channel == null) return null;
        String entry = Protocol.entry(intent.getIntExtra(Protocol.EXTRA_USER, 0), packageName, channel);
        return Protocol.parse(entry) == null ? null : entry;
    }

    private static String importEntries(String[] add) throws IOException {
        List<String> adds = new ArrayList<>();
        int invalid = 0;
        if (add != null) {
            for (String e : add) {
                if (Protocol.parse(e) != null) adds.add(e); else invalid++;
            }
        }
        int added = apply(adds, Collections.<String>emptyList())[0];
        log("Imported: " + added + " added, " + invalid + " invalid");
        return Protocol.importResult(added, invalid);
    }

    private static Bundle state() {
        Bundle b = new Bundle();
        b.putInt(Protocol.REPLY_VERSION, Protocol.HOOK_VERSION);
        b.putString(Protocol.REPLY_HOOKS, hookSummary);
        b.putBoolean(Protocol.REPLY_HOOK_OK, hookActive);
        String[] entries = new TreeSet<>(protectedEntries).toArray(new String[0]);
        b.putStringArray(Protocol.REPLY_PROTECTED, entries);
        b.putStringArray(Protocol.REPLY_NAMES, namesFor(entries));
        b.putStringArray(Protocol.REPLY_USERS, userList());
        synchronized (logLines) {
            b.putStringArray(Protocol.REPLY_LOG, logLines.toArray(new String[0]));
        }
        return b;
    }

    /** Names of the given protected entries; each app's channels are read once per call. */
    private static String[] namesFor(String[] entries) {
        Set<String> read = new HashSet<>();
        String[] names = new String[entries.length];
        // Budget for all names together, so the whole reply stays well inside the Binder buffer.
        int left = 40_000;
        for (int i = 0; i < entries.length; i++) {
            String[] p = Protocol.parse(entries[i]);
            if (p != null && read.add(p[0] + "|" + p[1])) {
                channelList(Integer.parseInt(p[0]), p[1], true);
            }
            String name = channelNameCache.get(entries[i]);
            // Without a name the app shows the channel id.
            names[i] = name == null || name.length() > left ? "" : name;
            left -= names[i].length();
        }
        return names;
    }

    /**
     * Installed apps of one user as "package\nsystem|installed|updated|size\nlabel", from system_server's
     * package manager. An updated system app counts as a normal app, because people treat it like one.
     */
    @SuppressWarnings("unchecked")
    private static String[] appList(Context context, int user) {
        PackageManager pm = context.getPackageManager();
        List<PackageInfo> packages = null;
        List<ApplicationInfo> apps = null;
        try {
            packages = (List<PackageInfo>) Reflect.call(pm, "getInstalledPackagesAsUser", 0, user);
        } catch (Throwable t) {
            log("Could not list the packages of user " + user + ": " + t);
        }
        if (packages == null) {
            // A failure reaches the caller, so the app shows an error instead of an empty list.
            apps = (List<ApplicationInfo>) Reflect.call(pm, "getInstalledApplicationsAsUser", 0, user);
        }
        int count = packages != null ? packages.size() : apps.size();
        List<String> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ApplicationInfo ai;
            long installed = 0, updated = 0;
            if (packages != null) {
                PackageInfo info = packages.get(i);
                ai = info.applicationInfo;
                installed = info.firstInstallTime;
                updated = info.lastUpdateTime;
            } else {
                ai = apps.get(i);
            }
            if (ai == null) continue;
            CharSequence label;
            try {
                label = ai.loadLabel(pm);
            } catch (Throwable t) {
                label = ai.packageName;
            }
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            result.add(ai.packageName + "\n" + (system ? 1 : 0) + "|" + installed + "|" + updated + "|"
                    + apkSize(ai) + "\n" + label);
        }
        return result.toArray(new String[0]);
    }

    /** Size of the app's APK files in bytes; 0 when they cannot be read. */
    private static long apkSize(ApplicationInfo ai) {
        long size = 0;
        try {
            if (ai.sourceDir != null) size += new File(ai.sourceDir).length();
            if (ai.splitSourceDirs != null) {
                for (String split : ai.splitSourceDirs) size += new File(split).length();
            }
        } catch (Throwable ignored) {
            // A size is only used for sorting.
        }
        return size;
    }

    /** The users of the device as "id|kind": 0 main user, 1 work profile, 2 other profile. */
    private static String[] userList() {
        Object service = nms;
        if (service == null) return new String[0];
        try {
            Context context = (Context) Reflect.call(service, "getContext");
            Object um = context.getSystemService(Context.USER_SERVICE);
            List<?> users = (List<?>) Reflect.call(um, "getUsers");
            List<String> result = new ArrayList<>();
            for (Object info : users) {
                int id = (Integer) Reflect.getField(info, "id");
                boolean profile = (Boolean) Reflect.call(info, "isProfile");
                boolean work = (Boolean) Reflect.call(info, "isManagedProfile");
                result.add(id + "|" + (!profile ? 0 : work ? 1 : 2));
            }
            return result.toArray(new String[0]);
        } catch (Throwable t) {
            return new String[0];
        }
    }

    /**
     * The notification channels of one app for one user, as "id\nname". A failure throws, so the app can
     * tell it from an app without channels; with quiet set the result is empty instead.
     */
    private static String[] channelList(int user, String packageName, boolean quiet) {
        Object service = nms;
        try {
            if (service == null || packageName == null) throw new IllegalStateException("not ready");
            Context context = (Context) Reflect.call(service, "getContext");
            // Asked for this user: an app may be installed in a work profile only.
            ApplicationInfo info = (ApplicationInfo) Reflect.call(
                    context.getPackageManager(), "getApplicationInfoAsUser", packageName, 0, user);
            int uid = user * PER_USER_RANGE + info.uid % PER_USER_RANGE;
            Object binder = Reflect.getField(service, "mService");
            Object slice = Reflect.call(binder, "getNotificationChannelsForPackage", packageName, uid, false);
            List<?> list = (List<?>) Reflect.call(slice, "getList");
            List<String> result = new ArrayList<>();
            for (Object o : list) {
                android.app.NotificationChannel channel = (android.app.NotificationChannel) o;
                String name = clip(String.valueOf(channel.getName()));
                result.add(channel.getId() + "\n" + name);
                String entry = Protocol.entry(user, packageName, channel.getId());
                if (protectedEntries.contains(entry)) channelNameCache.put(entry, name);
            }
            return result.toArray(new String[0]);
        } catch (Throwable t) {
            if (quiet) return new String[0];
            throw t;
        }
    }

    private static String clip(String name) {
        return name.length() > Protocol.MAX_NAME_CHARS ? name.substring(0, Protocol.MAX_NAME_CHARS) : name;
    }

    // ------------------------------------------------------------------ protected list

    /**
     * Applies changes, saves once and refreshes the active notifications. Returns {added, removed}.
     * Throws and changes nothing when the list cannot be saved, or when the saved list cannot be read
     * (saving would then erase it).
     */
    private static int[] apply(List<String> adds, List<String> removes) throws IOException {
        List<String> added = new ArrayList<>(), removed = new ArrayList<>();
        synchronized (LOCK) {
            if (listUnreadable) loadProtected();
            if (listUnreadable) throw new IOException("the saved protected list cannot be read");
            Set<String> next = new HashSet<>(protectedEntries);
            for (String e : removes) {
                if (next.remove(e)) removed.add(e);
            }
            for (String e : adds) {
                if (next.add(e)) added.add(e);
            }
            if (added.isEmpty() && removed.isEmpty()) return new int[] {0, 0};
            if (!added.isEmpty() && isTooLarge(next)) {
                throw new IOException("the protected list is full");
            }
            saveProtected(next);
            protectedEntries = Collections.unmodifiableSet(next);
        }
        for (String e : removed) {
            channelNameCache.remove(e);
            log("Unprotected a channel");
            refresh(e, false);
        }
        for (String e : added) {
            log("Protected a channel");
            refresh(e, true);
        }
        return new int[] {added.size(), removed.size()};
    }

    private static boolean isTooLarge(Set<String> entries) {
        if (entries.size() > Protocol.MAX_ENTRIES) return true;
        int chars = 0;
        for (String e : entries) chars += e.length();
        return chars > Protocol.MAX_LIST_CHARS;
    }

    private static void loadProtected() {
        Set<String> set = new HashSet<>();
        boolean failed = false;
        if (PROTECTED_FILE.exists()) {
            try (FileInputStream in = new AtomicFile(PROTECTED_FILE).openRead()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                while ((n = in.read(chunk)) > 0) buffer.write(chunk, 0, n);
                for (String line : new String(buffer.toByteArray(), StandardCharsets.UTF_8).split("\n")) {
                    if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                    if (line.isEmpty()) continue;
                    if (Protocol.parse(line) != null) {
                        set.add(line);
                    } else {
                        log("Ignored an invalid entry in the protected list");
                    }
                }
                log("Protected list loaded: " + set.size() + " channel(s)");
            } catch (Throwable t) {
                failed = true;
                set.clear();
                log("Could not read the protected list: " + t);
            }
        }
        synchronized (LOCK) {
            listUnreadable = failed;
            protectedEntries = Collections.unmodifiableSet(set);
        }
    }

    /** Callers hold LOCK. */
    private static void saveProtected(Set<String> entries) throws IOException {
        AtomicFile file = new AtomicFile(PROTECTED_FILE);
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            StringBuilder sb = new StringBuilder();
            for (String e : new TreeSet<>(entries)) sb.append(e).append('\n');
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (Throwable t) {
            if (out != null) file.failWrite(out);
            throw new IOException("could not write the protected list", t);
        }
    }

    // ------------------------------------------------------------------ refresh active notifications

    /**
     * Posts the channel's active notifications again, silently, under the app's own package and uid,
     * so a change of the list shows at once instead of at the app's next update. When unprotecting,
     * the flags the app originally posted are restored first. Failure is harmless: the change then
     * takes effect when the app posts again.
     */
    private static void refresh(String entry, boolean protectNow) {
        Object service = nms;
        String[] p = Protocol.parse(entry);
        if (service == null || p == null) return;
        try {
            int user = Integer.parseInt(p[0]);
            List<StatusBarNotification> targets = new ArrayList<>();
            synchronized (Reflect.getField(service, "mNotificationLock")) {
                List<?> active = (List<?>) Reflect.getField(service, "mNotificationList");
                for (Object record : active) {
                    StatusBarNotification sbn = (StatusBarNotification) Reflect.call(record, "getSbn");
                    if (Math.max(sbn.getUserId(), 0) == user && p[1].equals(sbn.getPackageName())
                            && p[2].equals(sbn.getNotification().getChannelId())) {
                        targets.add(sbn.clone());
                    }
                }
            }
            int count = 0;
            for (StatusBarNotification sbn : targets) {
                // The app may have cancelled or updated it since the list was copied.
                if (!isStillActive(service, sbn)) continue;
                Notification n = sbn.getNotification().clone();
                if (!protectNow) {
                    Integer original;
                    synchronized (originalFlags) {
                        original = originalFlags.remove(
                                notificationKey(user, p[1], sbn.getTag(), sbn.getId()));
                    }
                    if (original != null) {
                        n.flags = original;
                    } else {
                        // Best effort: remove all flags the hook may have added. If the app
                        // originally set any of these, they will be restored on its next post.
                        n.flags &= ~(FLAG_NO_DISMISS | Notification.FLAG_ONGOING_EVENT
                                | Notification.FLAG_NO_CLEAR);
                    }
                }
                if (enqueue(service, sbn, n)) count++;
            }
            if (count > 0) log("Posted " + count + " active notification(s) again");
        } catch (Throwable t) {
            log("Could not refresh active notifications: " + t.getClass().getName());
        }
    }

    /**
     * Checked right before posting again. The lock is not held while posting, because posting takes
     * other system locks; a cancel arriving between the two can still slip through.
     */
    private static boolean isStillActive(Object service, StatusBarNotification copy) {
        synchronized (Reflect.getField(service, "mNotificationLock")) {
            List<?> active = (List<?>) Reflect.getField(service, "mNotificationList");
            for (Object record : active) {
                StatusBarNotification sbn = (StatusBarNotification) Reflect.call(record, "getSbn");
                if (sbn.getKey().equals(copy.getKey())) return sbn.getPostTime() == copy.getPostTime();
            }
        }
        return false;
    }

    private static boolean enqueue(Object service, StatusBarNotification sbn, Notification n) {
        if (!prepareEnqueue(service.getClass())) return false;
        SELF_POST.set(true);
        try {
            Object[] base = {sbn.getPackageName(), sbn.getOpPkg(), sbn.getUid(), initialPid(sbn),
                    sbn.getTag(), sbn.getId(), n, sbn.getUserId()};
            Object[] extra;
            switch (enqueueShape) {
                case 11: extra = new Object[] {true /* postSilently */,
                        false /* byForegroundService */, true /* isAppProvided */}; break;
                case 10: extra = new Object[] {true /* postSilently */,
                        false /* byForegroundService */}; break;
                default: extra = new Object[] {false /* byForegroundService */}; break;
            }
            // Without postSilently, this flag keeps the update from making a sound.
            if (enqueueShape == 9) n.flags |= Notification.FLAG_ONLY_ALERT_ONCE;
            Object[] args = new Object[base.length + extra.length];
            System.arraycopy(base, 0, args, 0, base.length);
            System.arraycopy(extra, 0, args, base.length, extra.length);
            enqueueMethod.invoke(service, args);
            return true;
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            log("Could not post a notification again: " + cause.getClass().getName());
            return false;
        } finally {
            SELF_POST.set(false);
        }
    }

    /**
     * Finds enqueueNotificationInternal. Its parameter list ends with 3 flags on Android 16
     * (postSilently, byForegroundService, isAppProvided) and with 2 on Android 14 and 15
     * (postSilently, byForegroundService). The overload with 1 flag (byForegroundService) is the
     * last resort. Android 16 also has one ending in (byForegroundService, isAppProvided), so the
     * longest list has to be tried first.
     */
    private static boolean prepareEnqueue(Class<?> nmsClass) {
        if (enqueueMethod != null) return true;
        Class<?>[] base = {String.class, String.class, int.class, int.class, String.class,
                int.class, Notification.class, int.class};
        Class<?>[][] extras = {{boolean.class, boolean.class, boolean.class},
                {boolean.class, boolean.class}, {boolean.class}};
        for (Class<?>[] extra : extras) {
            Class<?>[] types = new Class<?>[base.length + extra.length];
            System.arraycopy(base, 0, types, 0, base.length);
            System.arraycopy(extra, 0, types, base.length, extra.length);
            Method m = Reflect.findExact(nmsClass, "enqueueNotificationInternal", types);
            if (m != null) {
                enqueueShape = types.length;
                enqueueMethod = m;
                return true;
            }
        }
        log("enqueueNotificationInternal not found; changes apply when the app posts again");
        return false;
    }

    /** StatusBarNotification.getInitialPid() is hidden, so it is read through reflection. */
    private static int initialPid(StatusBarNotification sbn) {
        try {
            return (Integer) Reflect.call(sbn, "getInitialPid");
        } catch (Throwable t) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ log

    private static final SimpleDateFormat LOG_FORMAT =
            new SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT);

    /** Writes to the framework log and to the app-visible ring buffer. Never logs notification content. */
    private static void log(String message) {
        Host h = host;
        if (h != null) h.log(message);
        String timestamp;
        synchronized (LOG_FORMAT) {
            timestamp = LOG_FORMAT.format(new Date());
        }
        String line = timestamp + "  " + message;
        synchronized (logLines) {
            if (logLines.size() >= MAX_LOG_LINES) logLines.removeFirst();
            logLines.addLast(line);
        }
    }
}
