package dev.evyrx.NotifLock

import android.app.Application
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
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
    /** User id to [UserKind], as far as the hook told. */
    val userKinds: Map<Int, Int> = emptyMap(),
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
    private val myUser = currentUserId()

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

    /** The search text of the app picker. It lives here so it survives opening an app and coming back. */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Tells the picker to jump to the top when it is opened. */
    private val scrollChannel = Channel<Unit>(Channel.CONFLATED)
    val scrollToTop = scrollChannel.receiveAsFlow()

    /** Set when a search, sort, filter or profile change is under way. */
    private var scrollPending = false
    /** Grows with every list that must be shown from the top. */
    private var listRevision = 0

    /** The picker's list after search, system filter and sorting, worked out off the main thread. */
    @OptIn(FlowPreview::class)
    val shownApps: StateFlow<Load<List<AppRef>>> = combine(
        _apps,
        _query.debounce { if (it.isEmpty()) 0L else 100L },
        _settings.map { it.sort to it.showSystem }.distinctUntilChanged(),
    ) { apps, q, options -> filterApps(apps, q, options.first, options.second) }
        .flowOn(Dispatchers.Default)
        // The revision travels with the list, so the picker moves to the top in the same frame that
        // shows the new order. Scrolling earlier would let the list follow the item that was on top.
        .map {
            if (it !is Load.Done) return@map it
            if (scrollPending) {
                scrollPending = false
                listRevision++
            }
            it.copy(revision = listRevision)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Load.Loading)

    /** Apps already read from the hook, per user, so lists and labels show without waiting. */
    private val _appCache = MutableStateFlow<Map<Int, List<AppRef>>>(emptyMap())
    val appCache: StateFlow<Map<Int, List<AppRef>>> = _appCache.asStateFlow()
    private val warming = mutableSetOf<Int>()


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
                userKinds = r.userKinds.ifEmpty { it.userKinds },
            )
        }
        warmLabels(r.channels)
    }

    /** Reads the apps of other users that have protected channels, so the home screen can name them. */
    private fun warmLabels(channels: List<ProtectedChannel>) {
        for (user in channels.map { it.user }.toSet()) {
            if (user == myUser || _appCache.value.containsKey(user) || !warming.add(user)) continue
            viewModelScope.launch {
                val extras = Bundle().apply { putInt(Protocol.EXTRA_USER, user) }
                val list = (client.send(Protocol.CMD_APPS, extras) as? HookResult.Ok)?.reply?.apps
                if (list != null) _appCache.update { it + (user to list) }
                warming.remove(user)
            }
        }
    }

    /** Sends a command and applies the answer. Returns null after telling the user why it failed. */
    private suspend fun execute(command: String, extras: Bundle? = null): HookResult.Ok? =
        when (val r = client.send(command, extras)) {
            is HookResult.Ok -> {
                apply(r.reply)
                r
            }
            HookResult.HookError -> {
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

    /** A quick second tap must not open the same kind of page again; returns false when it is ignored. */
    private fun push(page: Page): Boolean {
        if (_pages.value.lastOrNull()?.javaClass == page.javaClass) return false
        _pages.update { it + page }
        return true
    }

    fun pop() = _pages.update { it.dropLast(1) }

    fun openSettings() {
        push(Page.Settings)
    }

    fun openPicker() {
        if (_ui.value.status !is ModuleStatus.Active) {
            say(R.string.home_unavailable)
            return
        }
        if (!push(Page.Picker)) return
        _pickerUser.value = myUser
        _query.value = ""
        scrollChannel.trySend(Unit)
        loadApps()
    }

    fun selectUser(user: Int) {
        if (user == _pickerUser.value) return
        _pickerUser.value = user
        scrollPending = true
        loadApps()
    }

    fun setQuery(text: String) {
        if (text == _query.value) return
        _query.value = text
        scrollPending = true
    }

    /** Shows the cached list of the user at once, if there is one, and reads a fresh one from the hook. */
    fun loadApps() {
        val user = _pickerUser.value
        val token = ++appsToken
        val cached = _appCache.value[user]
        _apps.value = if (cached != null) Load.Done(cached, user = user) else Load.Loading
        viewModelScope.launch {
            val extras = Bundle().apply { putInt(Protocol.EXTRA_USER, user) }
            val r = client.send(Protocol.CMD_APPS, extras)
            if (token != appsToken) return@launch
            val list = (r as? HookResult.Ok)?.reply?.apps
            if (r is HookResult.Ok) apply(r.reply)
            if (list != null) {
                _appCache.update { it + (user to list) }
                _apps.value = Load.Done(list, user = user)
            } else if (cached == null) {
                _apps.value = Load.Failed
            }
        }
    }

    fun openChannels(user: Int, packageName: String, label: String) {
        if (!push(Page.Channels(user, packageName, label))) return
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
        viewModelScope.launch {
            // Asked again here: after a process restart the list on screen may still be empty, and
            // writing it would wipe the chosen backup file.
            val reply = (execute(Protocol.CMD_STATUS) ?: return@launch).reply
            val entries = reply.channels.map { it.entry }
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
            // Reads at most one character past the limit, so a huge file cannot exhaust memory.
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val buffer = CharArray(MAX_IMPORT_CHARS + 1)
                        var length = 0
                        while (length < buffer.size) {
                            val n = reader.read(buffer, length, buffer.size - length)
                            if (n < 0) break
                            length += n
                        }
                        String(buffer, 0, length)
                    }
                }.getOrNull()
            }
            if (text == null) {
                say(R.string.error_file)
                return@launch
            }
            val lines = text.lines().filter { it.isNotEmpty() }
            val valid = lines.filter { Protocol.parse(it) != null }.distinct()
            if (text.length > MAX_IMPORT_CHARS || valid.size > Protocol.MAX_ENTRIES ||
                valid.sumOf { it.length } > Protocol.MAX_LIST_CHARS
            ) {
                say(R.string.error_file_too_large)
                return@launch
            }
            val invalid = lines.count { Protocol.parse(it) == null }
            val extras = Bundle().apply { putStringArray(Protocol.EXTRA_ADD, valid.toTypedArray()) }
            val r = execute(Protocol.CMD_IMPORT, extras) ?: return@launch
            val counts = r.data?.split(",")?.mapNotNull { it.toIntOrNull() }
            if (counts != null && counts.size >= 2) {
                say(app.getString(R.string.settings_import_done, counts[0], counts[1] + invalid))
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

    fun setSort(sort: Int) {
        if (sort == _settings.value.sort) return
        update { it.copy(sort = sort) }
        scrollPending = true
    }

    fun setShowSystem(on: Boolean) {
        if (on == _settings.value.showSystem) return
        update { it.copy(showSystem = on) }
        scrollPending = true
    }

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
        if (s.status == ModuleStatus.NoResponse) {
            sb.append("\nThe module is not responding now; the data below is from its last answer.\n")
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
        const val MAX_IMPORT_CHARS = 100_000
    }
}

/** Search, system filter and sorting of the app picker. Runs off the main thread. */
private fun filterApps(apps: Load<List<AppRef>>, query: String, sort: Int, showSystem: Boolean): Load<List<AppRef>> {
    if (apps !is Load.Done) return apps
    val q = query.trim().lowercase()
    val list = apps.value.filter { (showSystem || !it.system) && (q.isEmpty() || it.search.contains(q)) }
    val byName = compareBy(Collator.getInstance()) { app: AppRef -> app.label }
    val sorted = when (sort) {
        AppSort.NAME_DESC -> list.sortedWith(byName.reversed())
        AppSort.SIZE_ASC -> list.sortedWith(compareBy<AppRef> { it.size }.then(byName))
        AppSort.SIZE_DESC -> list.sortedWith(compareByDescending<AppRef> { it.size }.then(byName))
        AppSort.INSTALLED -> list.sortedWith(compareByDescending<AppRef> { it.installed }.then(byName))
        AppSort.UPDATED -> list.sortedWith(compareByDescending<AppRef> { it.updated }.then(byName))
        else -> list.sortedWith(byName)
    }
    return apps.copy(value = sorted)
}
