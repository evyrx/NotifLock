package dev.evyrx.NotifLock

import android.app.Application
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserManager
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the home screen shows about the module and its protected channels. */
data class UiState(
    val status: ModuleStatus = ModuleStatus.Checking,
    val channels: List<ProtectedChannel> = emptyList(),
    val hooks: String = "",
    val hookVersion: Int? = null,
    val log: List<String> = emptyList(),
    val users: List<Int> = listOf(0),
)

/** A line for the snackbar, with an optional action. */
class UiMessage(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)

/**
 * The state of the app. Every change of the list is a command to the hook, which answers with the full
 * state, so this class never edits the list itself. A failed command shows a message and nothing else:
 * only a status check can mark the module as not responding.
 */
class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    private val client = HookClient(app)
    private val prefs = Prefs(app)
    private val myUser = Process.myUid() / PER_USER_RANGE

    private val _ui = MutableStateFlow(UiState(users = loadUsers()))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _settings = MutableStateFlow(prefs.load())
    val settings: StateFlow<UiSettings> = _settings.asStateFlow()

    private val _pages = MutableStateFlow<List<Page>>(emptyList())
    val pages: StateFlow<List<Page>> = _pages.asStateFlow()

    private val _apps = MutableStateFlow<Load<List<AppRef>>>(Load.Loading)
    val apps: StateFlow<Load<List<AppRef>>> = _apps.asStateFlow()

    private val _pickerUser = MutableStateFlow(myUser)
    val pickerUser: StateFlow<Int> = _pickerUser.asStateFlow()

    private val _channelList = MutableStateFlow<Load<List<ChannelRef>>>(Load.Loading)
    val channelList: StateFlow<Load<List<ChannelRef>>> = _channelList.asStateFlow()

    /** Channels with a command in flight, and the state they are going to. */
    private val _pending = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val pending: StateFlow<Map<String, Boolean>> = _pending.asStateFlow()

    private val messageChannel = Channel<UiMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    private var appsToken = 0
    private var channelsToken = 0

    // ------------------------------------------------------------------ status

    fun refresh(showChecking: Boolean = false) {
        if (showChecking) _ui.update { it.copy(status = ModuleStatus.Checking) }
        viewModelScope.launch {
            when (val r = client.send(Protocol.CMD_STATUS)) {
                is HookResult.Ok -> apply(r.reply)
                else -> _ui.update { it.copy(status = ModuleStatus.NoResponse) }
            }
        }
    }

    private fun apply(r: HookReply) {
        val status = when {
            r.version != Protocol.HOOK_VERSION -> ModuleStatus.RebootNeeded(r.version, Protocol.HOOK_VERSION)
            !r.hookOk -> ModuleStatus.HookMissing
            else -> ModuleStatus.Active(r.version)
        }
        _ui.update {
            it.copy(
                status = status,
                channels = r.channels,
                hooks = r.hooks,
                hookVersion = r.version,
                log = r.log,
            )
        }
    }

    /** Sends a command and applies the answer. Returns null after telling the user why it failed. */
    private suspend fun execute(command: String, extras: Bundle? = null): HookResult.Ok? =
        when (val r = client.send(command, extras)) {
            is HookResult.Ok -> {
                apply(r.reply)
                r
            }
            is HookResult.HookError -> {
                say(R.string.error_command)
                null
            }
            HookResult.NoAnswer -> {
                say(R.string.error_no_answer)
                null
            }
        }

    private fun say(@StringRes id: Int): Unit = say(app.getString(id))

    private fun say(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        messageChannel.trySend(UiMessage(text, action, onAction))
    }

    fun tell(@StringRes id: Int): Unit = say(id)

    // ------------------------------------------------------------------ protection

    private fun channelExtras(user: Int, packageName: String, channel: String) = Bundle().apply {
        putInt(Protocol.EXTRA_USER, user)
        putString(Protocol.EXTRA_PACKAGE, packageName)
        putString(Protocol.EXTRA_CHANNEL, channel)
    }

    fun setProtected(user: Int, packageName: String, channel: String, on: Boolean) {
        val key = Protocol.entry(user, packageName, channel)
        if (_pending.value.containsKey(key)) return
        _pending.update { it + (key to on) }
        viewModelScope.launch {
            execute(if (on) Protocol.CMD_PROTECT else Protocol.CMD_UNPROTECT, channelExtras(user, packageName, channel))
            _pending.update { it - key }
        }
    }

    /** Removes protection from the home screen; the snackbar offers to put it back. */
    fun remove(c: ProtectedChannel) {
        val key = c.entry
        if (_pending.value.containsKey(key)) return
        _pending.update { it + (key to false) }
        viewModelScope.launch {
            val ok = execute(Protocol.CMD_UNPROTECT, channelExtras(c.user, c.packageName, c.channelId))
            _pending.update { it - key }
            if (ok != null) {
                say(
                    app.getString(R.string.home_removed, c.displayName),
                    app.getString(R.string.common_undo),
                ) { setProtected(c.user, c.packageName, c.channelId, true) }
            }
        }
    }

    // ------------------------------------------------------------------ pages

    private fun push(page: Page) = _pages.update { it + page }

    fun pop() = _pages.update { it.dropLast(1) }

    fun openSettings() = push(Page.Settings)

    fun openPicker() {
        if (_ui.value.status !is ModuleStatus.Active) {
            say(R.string.home_unavailable)
            return
        }
        _pickerUser.value = myUser
        push(Page.Picker)
        loadApps()
    }

    fun selectUser(user: Int) {
        _pickerUser.value = user
        loadApps()
    }

    fun loadApps() {
        val user = _pickerUser.value
        val token = ++appsToken
        _apps.value = Load.Loading
        viewModelScope.launch {
            val extras = Bundle().apply { putInt(Protocol.EXTRA_USER, user) }
            val r = client.send(Protocol.CMD_APPS, extras)
            if (token != appsToken) return@launch
            val list = (r as? HookResult.Ok)?.reply?.apps
            if (r is HookResult.Ok) apply(r.reply)
            _apps.value = if (list != null) {
                Load.Done(list.sortedBy { it.label.lowercase() })
            } else {
                Load.Failed
            }
        }
    }

    fun openChannels(user: Int, packageName: String) {
        push(Page.Channels(user, packageName))
        loadChannels(user, packageName)
    }

    fun loadChannels(user: Int, packageName: String) {
        val token = ++channelsToken
        _channelList.value = Load.Loading
        viewModelScope.launch {
            val r = client.send(Protocol.CMD_CHANNELS, channelExtras(user, packageName, ""))
            if (token != channelsToken) return@launch
            val list = (r as? HookResult.Ok)?.reply?.appChannels
            if (r is HookResult.Ok) apply(r.reply)
            _channelList.value = if (list != null) {
                Load.Done(list.sortedBy { it.name.lowercase() })
            } else {
                Load.Failed
            }
        }
    }

    // ------------------------------------------------------------------ export and import

    fun exportTo(uri: Uri) {
        if (_ui.value.status == ModuleStatus.NoResponse) {
            say(R.string.error_no_answer)
            return
        }
        val entries = _ui.value.channels.map { it.entry }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(entries.joinToString(separator = "\n", postfix = if (entries.isEmpty()) "" else "\n")
                            .toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            if (ok) {
                say(app.resources.getQuantityString(R.plurals.settings_export_done, entries.size, entries.size))
            } else {
                say(R.string.error_file)
            }
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.useLines { seq ->
                        seq.take(MAX_IMPORT_LINES).filter { it.isNotEmpty() }.toList()
                    }
                }.getOrNull()
            }
            if (lines == null) {
                say(R.string.error_file)
                return@launch
            }
            val valid = lines.filter { Protocol.parse(it) != null }
            val extras = Bundle().apply { putStringArray(Protocol.EXTRA_ADD, valid.toTypedArray()) }
            val r = execute(Protocol.CMD_IMPORT, extras) ?: return@launch
            val counts = r.data?.split(",")?.mapNotNull { it.toIntOrNull() }
            if (counts != null && counts.size >= 3) {
                say(app.getString(R.string.settings_import_done, counts[0], counts[2] + (lines.size - valid.size)))
            }
        }
    }

    // ------------------------------------------------------------------ settings

    private fun update(change: (UiSettings) -> UiSettings) {
        val next = change(_settings.value)
        _settings.value = next
        prefs.save(next)
    }

    fun setMode(mode: Int) = update { it.copy(mode = mode) }
    fun setPureBlack(on: Boolean) = update { it.copy(pureBlack = on) }
    fun setDynamic(on: Boolean) = update { it.copy(dynamic = on) }
    fun setPalette(index: Int) = update { it.copy(palette = index) }
    fun setCustomColor(argb: Int) = update { it.copy(palette = Palettes.CUSTOM, customColor = argb) }

    // ------------------------------------------------------------------ diagnostics

    /** Text for bug reports. Kept in English on purpose so that maintainers can read it. */
    fun diagnostics(): String {
        val s = _ui.value
        val sb = StringBuilder()
        sb.append("NotifLock ").append(BuildConfig.VERSION_NAME).append('\n')
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", Android ")
            .append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        val loaded = s.hookVersion
        if (loaded == null) {
            sb.append("\nThe module did not answer.")
            return sb.toString()
        }
        sb.append("Module version ").append(loaded).append(" (app ").append(Protocol.HOOK_VERSION).append(")\n\n")
            .append(s.hooks).append("\n\nLog (newest first)\n")
        for (i in s.log.indices.reversed()) sb.append(s.log[i]).append('\n')
        return sb.toString()
    }

    private fun loadUsers(): List<Int> {
        val ids = app.getSystemService(UserManager::class.java)
            ?.userProfiles?.map { it.hashCode() }.orEmpty()
        return (ids + myUser).distinct().sorted()
    }

    val currentUser: Int get() = myUser

    private companion object {
        const val PER_USER_RANGE = 100000
        const val MAX_IMPORT_LINES = 20_000
    }
}
