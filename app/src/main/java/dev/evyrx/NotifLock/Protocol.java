package dev.evyrx.NotifLock;

/** Names and encodings shared by the app and the hook running in system_server. */
public final class Protocol {
    private Protocol() {}

    /** Version of the hook; the app warns when the loaded hook differs from its own. */
    public static final int HOOK_VERSION = 6;

    /** Upper bound of the protected list, so that replies and imports fit in one Binder transaction. */
    public static final int MAX_ENTRIES = 1000;
    /** Upper bound of all entries together, because channel ids can be long. */
    public static final int MAX_LIST_CHARS = 60_000;
    /** Longer channel names are cut before they go into a reply. */
    public static final int MAX_NAME_CHARS = 100;

    /** Signature permission that guards the command receiver. */
    public static final String PERMISSION = "dev.evyrx.NotifLock.permission.COMMAND";

    // Commands: ordered broadcasts sent to the package "android".
    public static final String CMD_STATUS = "dev.evyrx.NotifLock.STATUS";
    public static final String CMD_APPS = "dev.evyrx.NotifLock.APPS";
    public static final String CMD_CHANNELS = "dev.evyrx.NotifLock.CHANNELS";
    public static final String CMD_PROTECT = "dev.evyrx.NotifLock.PROTECT";
    public static final String CMD_UNPROTECT = "dev.evyrx.NotifLock.UNPROTECT";
    public static final String CMD_IMPORT = "dev.evyrx.NotifLock.IMPORT";

    // Command extras
    public static final String EXTRA_USER = "user";
    public static final String EXTRA_PACKAGE = "package";
    public static final String EXTRA_CHANNEL = "channel";
    /** Entries to add on import (String[]). */
    public static final String EXTRA_ADD = "add";

    // Reply extras. Every reply carries the version, hooks, protected entries and log.
    public static final String REPLY_VERSION = "version";
    public static final String REPLY_HOOKS = "hooks";
    public static final String REPLY_PROTECTED = "protected";
    /** Channel names, one per protected entry in the same order ("" when the name is unknown). */
    public static final String REPLY_NAMES = "names";
    /** True when the notification hook is installed. */
    public static final String REPLY_HOOK_OK = "hook_ok";
    public static final String REPLY_LOG = "log";
    /**
     * Installed apps as "package\nsystem|installed|updated|size\nlabel", read by system_server so app
     * hiders cannot affect it. System is 1 or 0, the times are milliseconds, the size is bytes.
     */
    public static final String REPLY_APPS = "apps";
    /** Users as "id|kind": kind 0 is a main user, 1 a work profile, 2 any other profile. */
    public static final String REPLY_USERS = "users";
    /** Channels of one app as "id\nname". */
    public static final String REPLY_CHANNELS = "channels";

    private static final String PACKAGE_PATTERN = "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)*";

    /**
     * A protected channel: "userId|package|channelId". The channel id is last because it can
     * contain any character except a line break.
     */
    public static String entry(int user, String packageName, String channelId) {
        return user + "|" + packageName + "|" + channelId;
    }

    /** Splits an entry into {user, package, channel}; null when it is not valid. */
    public static String[] parse(String entry) {
        if (entry == null) return null;
        String[] p = entry.split("\\|", 3);
        if (p.length != 3) return null;
        if (!p[0].matches("[0-9]{1,9}")) return null;
        if (!p[1].matches(PACKAGE_PATTERN)) return null;
        if (p[2].isEmpty() || p[2].indexOf('\n') >= 0 || p[2].indexOf('\r') >= 0) return null;
        return p;
    }

    /** Result data of CMD_IMPORT: "added,invalid". */
    public static String importResult(int added, int invalid) {
        return added + "," + invalid;
    }
}
