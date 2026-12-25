package dev.evyrx.NotifLock

import android.os.Bundle
import android.os.Process

private const val PER_USER_RANGE = 100000

/** The Android user this app runs as. */
fun currentUserId(): Int = Process.myUid() / PER_USER_RANGE

/**
 * An installed app as reported by the hook. [system] is true for apps that came with the phone and were
 * never updated; [installed] and [updated] are times in milliseconds and [size] is the APK size in bytes.
 */
data class AppRef(
    val packageName: String,
    val label: String,
    val system: Boolean = false,
    val installed: Long = 0,
    val updated: Long = 0,
    val size: Long = 0,
) {
    /** Lower-case text the search looks in; built once, not on every key press. */
    val search: String = (label + "\n" + packageName).lowercase()
}

/** Ways to order the app list. The numbers are stored in the settings, so they must not change. */
object AppSort {
    const val NAME_ASC = 0
    const val NAME_DESC = 1
    const val SIZE_ASC = 2
    const val SIZE_DESC = 3
    const val INSTALLED = 4
    const val UPDATED = 5
}

/** What kind of user the hook reported: the main user, a work profile or any other profile. */
object UserKind {
    const val MAIN = 0
    const val WORK = 1
    const val OTHER = 2
}

/** A notification channel of one app. [name] falls back to the id when the app gave none. */
data class ChannelRef(val id: String, val name: String)

/** A protected channel. [name] is empty when the hook could not read it (for example the app is gone). */
data class ProtectedChannel(
    val user: Int,
    val packageName: String,
    val channelId: String,
    val name: String,
) {
    val entry: String get() = Protocol.entry(user, packageName, channelId)
    val displayName: String get() = name.ifEmpty { channelId }
}

/** The hook's answer to every command: its state, plus the extras of the command that was sent. */
class HookReply(b: Bundle) {
    val version: Int = b.getInt(Protocol.REPLY_VERSION)
    val hookOk: Boolean = b.getBoolean(Protocol.REPLY_HOOK_OK)
    val hooks: String = b.getString(Protocol.REPLY_HOOKS) ?: ""
    val log: List<String> = b.getStringArray(Protocol.REPLY_LOG)?.toList() ?: emptyList()
    val channels: List<ProtectedChannel>
    val apps: List<AppRef>?
    val appChannels: List<ChannelRef>?

    /** User id to [UserKind]; empty when the hook could not tell. */
    val userKinds: Map<Int, Int>

    init {
        val entries = b.getStringArray(Protocol.REPLY_PROTECTED) ?: emptyArray()
        val names = b.getStringArray(Protocol.REPLY_NAMES) ?: emptyArray()
        channels = entries.mapIndexedNotNull { i, e ->
            val p = Protocol.parse(e) ?: return@mapIndexedNotNull null
            ProtectedChannel(p[0].toInt(), p[1], p[2], names.getOrNull(i) ?: "")
        }
        userKinds = b.getStringArray(Protocol.REPLY_USERS)?.mapNotNull { s ->
            val parts = s.split('|')
            val id = parts.getOrNull(0)?.toIntOrNull()
            val kind = parts.getOrNull(1)?.toIntOrNull()
            if (id != null && kind != null) id to kind else null
        }?.toMap().orEmpty()
        apps = b.getStringArray(Protocol.REPLY_APPS)?.mapNotNull { s ->
            val first = s.indexOf('\n')
            val second = if (first > 0) s.indexOf('\n', first + 1) else -1
            if (second < 0) return@mapNotNull null
            val meta = s.substring(first + 1, second).split('|')
            AppRef(
                packageName = s.substring(0, first),
                label = s.substring(second + 1),
                system = meta.getOrNull(0) == "1",
                installed = meta.getOrNull(1)?.toLongOrNull() ?: 0,
                updated = meta.getOrNull(2)?.toLongOrNull() ?: 0,
                size = meta.getOrNull(3)?.toLongOrNull() ?: 0,
            )
        }
        appChannels = b.getStringArray(Protocol.REPLY_CHANNELS)?.map { s ->
            val nl = s.indexOf('\n')
            val id = if (nl < 0) s else s.substring(0, nl)
            val name = if (nl < 0) "" else s.substring(nl + 1)
            ChannelRef(id, name.ifEmpty { id })
        }
    }
}

sealed interface HookResult {
    /** The hook answered. [data] is the result data of the command (import counts). */
    data class Ok(val reply: HookReply, val data: String?) : HookResult

    /** The hook answered with an error; the reason is in its log. */
    data object HookError : HookResult

    /** Nothing answered in time: the module is not loaded or system_server is busy. */
    data object NoAnswer : HookResult
}

/** What the home screen says about the module. A failed command never changes this; only a status check does. */
sealed interface ModuleStatus {
    data object Checking : ModuleStatus
    data class Active(val version: Int) : ModuleStatus
    data object NoResponse : ModuleStatus
    data class RebootNeeded(val loaded: Int, val expected: Int) : ModuleStatus
    data object HookMissing : ModuleStatus
}

/** Loading state of a list that comes from the hook. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    /**
     * [revision] changes when the list has to be shown from the top again. [user] is the profile an
     * app list was loaded for.
     */
    data class Done<T>(val value: T, val revision: Int = 0, val user: Int = 0) : Load<T>
}

/** Pages that open on top of the home screen. */
sealed interface Page {
    data object Picker : Page

    data object Settings : Page

    data class Channels(val user: Int, val packageName: String, val label: String) : Page
}

/** Look and feel choices, kept in SharedPreferences. */
data class UiSettings(
    val mode: Int = MODE_SYSTEM,
    val pureBlack: Boolean = false,
    val dynamic: Boolean = true,
    /** Index into [Palettes.list], or [Palettes.CUSTOM]. */
    val palette: Int = 0,
    val customColor: Int = DEFAULT_CUSTOM,
    /** One of [AppSort] for the app list. */
    val sort: Int = AppSort.NAME_ASC,
    val showSystem: Boolean = false,
) {
    companion object {
        const val MODE_SYSTEM = 0
        const val MODE_LIGHT = 1
        const val MODE_DARK = 2
        const val DEFAULT_CUSTOM = 0xFF2E7D6B.toInt()
    }
}
