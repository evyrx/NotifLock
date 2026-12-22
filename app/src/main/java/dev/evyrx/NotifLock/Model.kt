package dev.evyrx.NotifLock

import android.os.Bundle

/** An installed app as reported by the hook. */
data class AppRef(val packageName: String, val label: String)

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

    init {
        val entries = b.getStringArray(Protocol.REPLY_PROTECTED) ?: emptyArray()
        val names = b.getStringArray(Protocol.REPLY_NAMES) ?: emptyArray()
        channels = entries.mapIndexedNotNull { i, e ->
            val p = Protocol.parse(e) ?: return@mapIndexedNotNull null
            ProtectedChannel(p[0].toInt(), p[1], p[2], names.getOrNull(i) ?: "")
        }
        apps = b.getStringArray(Protocol.REPLY_APPS)?.mapNotNull { s ->
            val nl = s.indexOf('\n')
            if (nl > 0) AppRef(s.substring(0, nl), s.substring(nl + 1)) else null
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

    /** The hook answered with an error. */
    data class HookError(val message: String) : HookResult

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
    data class Done<T>(val value: T) : Load<T>
}

/** Pages that open on top of the home screen. [depth] orders the transitions. */
sealed interface Page {
    val depth: Int

    data object Picker : Page {
        override val depth = 1
    }

    data object Settings : Page {
        override val depth = 1
    }

    data class Channels(val user: Int, val packageName: String) : Page {
        override val depth = 2
    }
}

/** Look and feel choices, kept in SharedPreferences. */
data class UiSettings(
    val mode: Int = MODE_SYSTEM,
    val pureBlack: Boolean = false,
    val dynamic: Boolean = true,
    /** Index into [Palettes.list], or [Palettes.CUSTOM]. */
    val palette: Int = 0,
    val customColor: Int = DEFAULT_CUSTOM,
) {
    companion object {
        const val MODE_SYSTEM = 0
        const val MODE_LIGHT = 1
        const val MODE_DARK = 2
        const val DEFAULT_CUSTOM = 0xFF2E7D6B.toInt()
    }
}
