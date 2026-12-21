package dev.evyrx.NotifLock;

/** Names and encodings shared by the app and the hook running in system_server. */
final class Protocol {
    private Protocol() {}

    /** Version of the hook; the app warns when the loaded hook differs from its own. */
    static final int HOOK_VERSION = 1;

    /** Signature permission that guards the command receiver. */
    static final String PERMISSION = "dev.evyrx.NotifLock.permission.COMMAND";

    // Commands: ordered broadcasts sent to the package "android".
    static final String CMD_STATUS = "dev.evyrx.NotifLock.STATUS";
    static final String CMD_APPS = "dev.evyrx.NotifLock.APPS";
    static final String CMD_CHANNELS = "dev.evyrx.NotifLock.CHANNELS";
    static final String CMD_PROTECT = "dev.evyrx.NotifLock.PROTECT";
    static final String CMD_UNPROTECT = "dev.evyrx.NotifLock.UNPROTECT";
    static final String CMD_IMPORT = "dev.evyrx.NotifLock.IMPORT";

    // Command extras
    static final String EXTRA_USER = "user";
    static final String EXTRA_PACKAGE = "package";
    static final String EXTRA_CHANNEL = "channel";
    /** Entries to add and to remove on import (String[]). */
    static final String EXTRA_ADD = "add";
    static final String EXTRA_REMOVE = "remove";

    // Reply extras. Every reply carries the version, hooks, protected entries and log.
    static final String REPLY_VERSION = "version";
    static final String REPLY_HOOKS = "hooks";
    static final String REPLY_PROTECTED = "protected";
    static final String REPLY_LOG = "log";
    /** Installed apps as "package\nlabel", read by system_server so app hiders cannot affect it. */
    static final String REPLY_APPS = "apps";
    /** Channels of one app as "id\nname". */
    static final String REPLY_CHANNELS = "channels";

    private static final String PACKAGE_PATTERN = "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)*";

    /**
     * A protected channel: "userId|package|channelId". The channel id is last because it can
     * contain any character except a line break.
     */
    static String entry(int user, String packageName, String channelId) {
        return user + "|" + packageName + "|" + channelId;
    }

    /** Splits an entry into {user, package, channel}; null when it is not valid. */
    static String[] parse(String entry) {
        if (entry == null) return null;
        String[] p = entry.split("\\|", 3);
        if (p.length != 3) return null;
        if (!p[0].matches("[0-9]{1,9}")) return null;
        if (!p[1].matches(PACKAGE_PATTERN)) return null;
        if (p[2].isEmpty() || p[2].indexOf('\n') >= 0 || p[2].indexOf('\r') >= 0) return null;
        return p;
    }

    /** Result data of CMD_IMPORT: "added,removed,invalid". */
    static String importResult(int added, int removed, int invalid) {
        return added + "," + removed + "," + invalid;
    }
}
