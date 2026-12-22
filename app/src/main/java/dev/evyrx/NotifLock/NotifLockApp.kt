@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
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
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val SOURCE_URL = "https://github.com/evyrx/NotifLock"

/** Easing of the page slide: quick start, long soft landing. */
private val emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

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
    // The page shrinks while the gesture is held. When it is let go, the page change plays its own slide
    // while the shrink eases back, so nothing snaps.
    PredictiveBackHandler(enabled = top != null) { progress ->
        try {
            progress.collect { back.snapTo(it.progress) }
            vm.pop()
            scope.launch { back.animateTo(0f, tween(300, easing = emphasized)) }
        } catch (e: CancellationException) {
            scope.launch { back.animateTo(0f, tween(200)) }
        }
    }

    val protectedEntries = remember(ui.channels) { ui.channels.map { it.entry }.toSet() }
    val cs = MaterialTheme.colorScheme
    val active = ui.status is ModuleStatus.Active

    Scaffold(
        containerColor = cs.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (top == null) {
                ExtendedFloatingActionButton(
                    onClick = vm::openPicker,
                    containerColor = if (active) cs.primaryContainer else cs.surfaceContainerHighest,
                    contentColor = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.home_protect))
                }
            }
        },
    ) { _ ->
        AnimatedContent(
            targetState = top,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = back.value
                    val scale = 1f - 0.08f * p
                    scaleX = scale
                    scaleY = scale
                    clip = p > 0f
                    shape = RoundedCornerShape((40f * p).dp)
                },
            transitionSpec = {
                // Fade through: the old page is gone before the new one shows, so they never overlap.
                val dir = if ((targetState?.depth ?: 0) >= (initialState?.depth ?: 0)) 1 else -1
                val enter = fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) +
                    slideInHorizontally(tween(300, easing = emphasized)) { dir * it / 12 }
                val exit = fadeOut(tween(90, easing = FastOutLinearInEasing)) +
                    slideOutHorizontally(tween(300, easing = emphasized)) { -dir * it / 12 }
                enter togetherWith exit
            },
            label = "page",
        ) { page ->
            when (page) {
                null -> HomeScreen(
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
                Page.Settings -> SettingsScreen(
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
                Page.Picker -> PickerScreen(
                    users = ui.users,
                    kinds = ui.userKinds,
                    selectedUser = pickerUser,
                    apps = shown,
                    initialQuery = vm.query.value,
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
                is Page.Channels -> ChannelsScreen(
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
