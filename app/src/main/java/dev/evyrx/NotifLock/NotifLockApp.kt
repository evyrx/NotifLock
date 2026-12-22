@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlin.coroutines.cancellation.CancellationException

private const val SOURCE_URL = "https://github.com/evyrx/NotifLock"

/** The app label for the user's own apps; the package name for anything this user cannot see. */
private fun appLabel(context: Context, user: Int, packageName: String): String {
    if (user != Process.myUid() / 100000) return packageName
    val pm = context.packageManager
    return try {
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }
}

@Suppress("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun NotifLockApp(vm: AppViewModel) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val pickerUser by vm.pickerUser.collectAsStateWithLifecycle()
    val channelList by vm.channelList.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    val homeList = rememberLazyListState()
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showColor by rememberSaveable { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }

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
    PredictiveBackHandler(enabled = top != null) { progress ->
        try {
            progress.collect { backProgress = it.progress }
            vm.pop()
            backProgress = 0f
        } catch (e: CancellationException) {
            backProgress = 0f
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
                    val scale = 1f - 0.08f * backProgress
                    scaleX = scale
                    scaleY = scale
                    clip = backProgress > 0f
                    shape = RoundedCornerShape((40f * backProgress).dp)
                },
            transitionSpec = {
                val forward = (targetState?.depth ?: 0) >= (initialState?.depth ?: 0)
                if (forward) {
                    (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(320)) { -it / 8 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(tween(320)) { -it / 8 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(320)) { it / 4 } + fadeOut(tween(160)))
                }
            },
            label = "page",
        ) { page ->
            when (page) {
                null -> HomeScreen(
                    state = ui,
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
                    currentUser = vm.currentUser,
                    selectedUser = pickerUser,
                    apps = apps,
                    onBack = vm::pop,
                    onUser = vm::selectUser,
                    onPick = { app -> vm.openChannels(pickerUser, app.packageName) },
                    onRetry = vm::loadApps,
                )
                is Page.Channels -> ChannelsScreen(
                    user = page.user,
                    packageName = page.packageName,
                    label = appLabel(context, page.user, page.packageName),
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
