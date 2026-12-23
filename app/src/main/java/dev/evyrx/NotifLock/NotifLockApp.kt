@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

private const val SOURCE_URL = "https://github.com/evyrx/NotifLock"

private const val LAYER_NONE = 0
private const val LAYER_PICKER = 1
private const val LAYER_SETTINGS = 2
private const val LAYER_CHANNELS = 3

private fun layerOf(page: Page?): Int = when (page) {
    Page.Picker -> LAYER_PICKER
    Page.Settings -> LAYER_SETTINGS
    is Page.Channels -> LAYER_CHANNELS
    null -> LAYER_NONE
}

/**
 * One page on top of the home screen, the way HFW does it: home stays composed underneath, the page is a
 * full-screen layer that slides in from the right and slides out again. While the back gesture is held
 * only this layer shrinks and follows the finger, and home shows through behind it.
 */
@Composable
private fun PageLayer(
    visible: Boolean,
    backProgress: () -> Float,
    backDir: () -> Float,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(200)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                // Swallow touches so nothing reaches the page underneath.
                .pointerInput(Unit) { detectTapGestures { } }
                .graphicsLayer {
                    val p = backProgress()
                    val scale = 1f - 0.10f * p
                    scaleX = scale
                    scaleY = scale
                    translationX = backDir() * p * 28.dp.toPx()
                    shape = RoundedCornerShape((28f * p).dp)
                    clip = p > 0f
                },
            content = content,
        )
    }
}

@Suppress("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun NotifLockApp(vm: AppViewModel) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val shown by vm.shownApps.collectAsStateWithLifecycle()
    val appCache by vm.appCache.collectAsStateWithLifecycle()
    val pickerUser by vm.pickerUser.collectAsStateWithLifecycle()
    val channelList by vm.channelList.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    val homeList = rememberLazyListState()
    val pickerList = rememberLazyListState()
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showColor by rememberSaveable { mutableStateOf(false) }
    val back = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            val result = snackbar.showSnackbar(m.text, m.action, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFrom(uri)
    }

    val top = pages.lastOrNull()
    // Back gesture: the top layer shrinks and slides with the finger. Letting go commits and the layer
    // slides out from where it is; backing out springs it back.
    var backLayer by remember { mutableIntStateOf(LAYER_NONE) }
    var backDir by remember { mutableFloatStateOf(1f) }
    var resetJob by remember { mutableStateOf<Job?>(null) }
    PredictiveBackHandler(enabled = top != null) { progress ->
        try {
            var first = true
            progress.collect { event ->
                if (first) {
                    // A new gesture: forget the reset of the last one and pick the layer under the finger.
                    first = false
                    resetJob?.cancel()
                    backLayer = layerOf(top)
                }
                backDir = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                back.snapTo(event.progress)
            }
            vm.pop()
            resetJob = scope.launch {
                delay(300)
                back.snapTo(0f)
                backLayer = LAYER_NONE
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                back.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                backLayer = LAYER_NONE
            }
        }
    }
    // The channels layer keeps its last page while it slides out.
    val lastChannels = remember { arrayOfNulls<Page.Channels>(1) }
    if (top is Page.Channels) lastChannels[0] = top

    val protectedEntries = remember(ui.channels) { ui.channels.map { it.entry }.toSet() }
    val cs = MaterialTheme.colorScheme
    val active = ui.status is ModuleStatus.Active

    val snackbarGap by animateDpAsState(if (top == null) 88.dp else 16.dp, label = "snackbar gap")
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Scaffold(
            containerColor = cs.background,
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = vm::openPicker,
                    containerColor = if (active) cs.primaryContainer else cs.surfaceContainerHighest,
                    contentColor = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.home_protect))
                }
            },
        ) { _ ->
            HomeScreen(
                state = ui,
                appCache = appCache,
                listState = homeList,
                pending = pending,
                onSettings = vm::openSettings,
                onRetry = { vm.refresh(showChecking = true) },
                onDetails = { showDiagnostics = true },
                onOpenApp = vm::openChannels,
                onRemove = vm::remove,
            )
        }

        PageLayer(
            visible = pages.contains(Page.Picker),
            backProgress = { if (backLayer == LAYER_PICKER) back.value else 0f },
            backDir = { backDir },
        ) {
            PickerScreen(
                users = ui.users,
                kinds = ui.userKinds,
                selectedUser = pickerUser,
                apps = shown,
                initialQuery = remember { vm.query.value },
                sort = settings.sort,
                showSystem = settings.showSystem,
                listState = pickerList,
                scrollToTop = vm.scrollToTop,
                onBack = vm::pop,
                onUser = vm::selectUser,
                onQuery = vm::setQuery,
                onSort = vm::setSort,
                onShowSystem = vm::setShowSystem,
                onPick = { app -> vm.openChannels(pickerUser, app.packageName, app.label) },
                onRetry = vm::loadApps,
            )
        }
        PageLayer(
            visible = pages.contains(Page.Settings),
            backProgress = { if (backLayer == LAYER_SETTINGS) back.value else 0f },
            backDir = { backDir },
        ) {
            SettingsScreen(
                settings = settings,
                onBack = vm::pop,
                onMode = vm::setMode,
                onPureBlack = vm::setPureBlack,
                onDynamic = vm::setDynamic,
                onPalette = vm::setPalette,
                onCustomColor = { showColor = true },
                onExport = { exportLauncher.launch("notiflock-protected.txt") },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onDiagnostics = { showDiagnostics = true },
                onAbout = { showAbout = true },
            )
        }
        PageLayer(
            visible = top is Page.Channels,
            backProgress = { if (backLayer == LAYER_CHANNELS) back.value else 0f },
            backDir = { backDir },
        ) {
            val page = lastChannels[0]
            if (page != null) {
                ChannelsScreen(
                    user = page.user,
                    packageName = page.packageName,
                    label = page.label,
                    subtitle = if (page.user == vm.currentUser) {
                        page.packageName
                    } else {
                        page.packageName + " · " + profileName(page.user, ui.userKinds)
                    },
                    channels = channelList,
                    protectedEntries = protectedEntries,
                    pending = pending,
                    onBack = vm::pop,
                    onToggle = { c, on -> vm.setProtected(page.user, page.packageName, c.id, on) },
                    onRetry = { vm.loadChannels(page.user, page.packageName) },
                )
            }
        }

        // Above the pages, so messages from a page show; clear of the button while home is on screen.
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, bottom = snackbarGap),
        )
    }

    if (showDiagnostics) {
        val text = remember(ui) { vm.diagnostics() }
        AlertDialog(
            onDismissRequest = { showDiagnostics = false },
            title = { Text(stringResource(R.string.settings_diagnostics)) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("NotifLock", text))
                    vm.tell(R.string.common_copied)
                }) { Text(stringResource(R.string.common_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiagnostics = false }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text(stringResource(R.string.app_name)) },
            text = {
                Column {
                    Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, Protocol.HOOK_VERSION))
                    Text(
                        stringResource(R.string.about_license),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (e: RuntimeException) {
                        // No browser installed.
                    }
                }) { Text(stringResource(R.string.about_source)) }
            },
            dismissButton = {
                TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }

    if (showColor) {
        ColorDialog(
            initial = settings.customColor,
            onDismiss = { showColor = false },
            onApply = {
                vm.setCustomColor(it)
                showColor = false
            },
        )
    }
}

/** Custom palette color: a hue slider and a hex field that follow each other. */
@Composable
private fun ColorDialog(initial: Int, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var hex by remember { mutableStateOf(String.format(Locale.ROOT, "%06X", initial and 0xFFFFFF)) }
    val color = Color.hsl(hue.coerceIn(0f, 359f), 0.6f, 0.45f)
    val shown = parseHex(hex) ?: color.toArgb()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_custom_color)) },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(shown)),
                )
                Slider(
                    value = hue,
                    onValueChange = {
                        hue = it
                        hex = String.format(
                            Locale.ROOT, "%06X",
                            Color.hsl(it.coerceIn(0f, 359f), 0.6f, 0.45f).toArgb() and 0xFFFFFF,
                        )
                    },
                    valueRange = 0f..359f,
                    modifier = Modifier.padding(top = 16.dp),
                )
                TextField(
                    value = hex,
                    onValueChange = { text ->
                        hex = text.take(6).uppercase(Locale.ROOT)
                        parseHex(hex)?.let { argb ->
                            val out = FloatArray(3)
                            android.graphics.Color.colorToHSV(argb, out)
                            hue = out[0]
                        }
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_hex_hint)) },
                    isError = parseHex(hex) == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(parseHex(hex) ?: color.toArgb()) }, enabled = parseHex(hex) != null) {
                Text(stringResource(R.string.common_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

private fun parseHex(text: String): Int? =
    if (text.length == 6 && text.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) {
        0xFF000000.toInt() or text.toInt(16)
    } else {
        null
    }
