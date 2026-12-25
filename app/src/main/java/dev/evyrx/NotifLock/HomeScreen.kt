@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One app with protected channels, as shown on the home screen. */
private class AppGroup(
    val user: Int,
    val packageName: String,
    val label: String,
    val installedHere: Boolean,
    val channels: List<ProtectedChannel>,
)

private fun buildGroups(
    context: Context,
    channels: List<ProtectedChannel>,
    cache: Map<Int, List<AppRef>>,
): List<AppGroup> {
    val pm = context.packageManager
    val me = currentUserId()
    return channels
        .groupBy { it.user to it.packageName }
        .map { (key, list) ->
            val (user, pkg) = key
            var label = cache[user]?.firstOrNull { it.packageName == pkg }?.label ?: pkg
            var installed = false
            if (user == me) {
                try {
                    label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    installed = true
                } catch (e: PackageManager.NameNotFoundException) {
                    // Keep the package name; the card says the app is not installed.
                }
            }
            AppGroup(user, pkg, label, installed, list.sortedBy { it.displayName.lowercase() })
        }
        .sortedWith(compareBy({ it.label.lowercase() }, { it.user }))
}

@Composable
fun HomeScreen(
    state: UiState,
    appCache: Map<Int, List<AppRef>>,
    listState: LazyListState,
    pending: Map<String, Boolean>,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    onOpenApp: (user: Int, packageName: String, label: String) -> Unit,
    onRemove: (ProtectedChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val groups = remember(state.channels, appCache) { buildGroups(context, state.channels, appCache) }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            item(key = "header") { HomeHeader(onSettings) }
            item(key = "status") {
                StatusCard(
                    state.status,
                    onRetry,
                    onDetails,
                    Modifier.staggerIn(0, listState).padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
            if (groups.isEmpty()) {
                if (state.status is ModuleStatus.Active) {
                    item(key = "empty") { EmptyState(Modifier.fillParentMaxHeight(0.6f)) }
                }
            } else {
                item(key = "section") { SectionTitle(stringResource(R.string.home_section_protected)) }
                groups.forEachIndexed { index, g ->
                    item(key = "app:${g.user}:${g.packageName}") {
                        AppGroupCard(
                            g,
                            state.userKinds,
                            pending,
                            onOpenApp,
                            onRemove,
                            Modifier.animateItem().staggerIn(1 + index, listState),
                        )
                    }
                }
            }
            // Room for the Protect button and the navigation bar.
            item(key = "end") {
                Spacer(Modifier.height(96.dp))
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun HomeHeader(onSettings: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(cs.surfaceContainer, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .statusBarsPadding()
            .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = cs.primary,
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_title))
        }
    }
}

@Composable
private fun StatusCard(
    status: ModuleStatus,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val title: String
    val body: String
    val badge: Boolean?
    val container: Color
    val content: Color
    var retry = false
    when (status) {
        ModuleStatus.Checking -> {
            title = stringResource(R.string.status_checking_title)
            body = stringResource(R.string.status_checking_body)
            badge = null
            container = cs.secondaryContainer
            content = cs.onSecondaryContainer
        }
        is ModuleStatus.Active -> {
            title = stringResource(R.string.status_active_title)
            body = stringResource(R.string.status_active_body)
            badge = true
            container = cs.primaryContainer
            content = cs.onPrimaryContainer
        }
        ModuleStatus.NoResponse -> {
            title = stringResource(R.string.status_no_response_title)
            body = stringResource(
                if (currentUserId() == 0) R.string.status_no_response_body else R.string.status_main_user_only_body,
            )
            badge = false
            container = cs.errorContainer
            content = cs.onErrorContainer
            retry = true
        }
        is ModuleStatus.RebootNeeded -> {
            title = stringResource(R.string.status_reboot_title)
            body = stringResource(R.string.status_reboot_body, status.loaded, status.expected)
            badge = false
            container = cs.errorContainer
            content = cs.onErrorContainer
        }
        ModuleStatus.HookMissing -> {
            title = stringResource(R.string.status_unavailable_title)
            body = stringResource(R.string.status_unavailable_body)
            badge = false
            container = cs.errorContainer
            content = cs.onErrorContainer
        }
    }
    Surface(
        onClick = onDetails,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = container,
        contentColor = content,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusBell(badge, content, size = 40.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (status != ModuleStatus.Checking) {
                    Text(
                        stringResource(R.string.status_tap_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (retry) TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
        }
    }
}

/** No frame, just a bell and two lines, centered in the space below the status card. */
@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Rounded.Notifications,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp),
        )
        Text(
            stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** One app: a header row that opens its channels, then one row per protected channel with a remove button. */
@Composable
private fun AppGroupCard(
    g: AppGroup,
    kinds: Map<Int, Int>,
    pending: Map<String, Boolean>,
    onOpenApp: (Int, String, String) -> Unit,
    onRemove: (ProtectedChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val count = 1 + g.channels.size
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SegmentRow(segmentShape(0, count), onClick = { onOpenApp(g.user, g.packageName, g.label) }) {
            AppIcon(g.packageName, g.user, 44.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    g.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val where = when {
                    g.user != currentUserId() -> profileName(g.user, kinds) + " · " + g.packageName
                    !g.installedHere -> stringResource(R.string.home_not_installed)
                    else -> g.packageName
                }
                Text(
                    where,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = cs.onSurfaceVariant)
        }
        g.channels.forEachIndexed { i, c ->
            SegmentRow(segmentShape(i + 1, count)) {
                Text(
                    c.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onRemove(c) }, enabled = !pending.containsKey(c.entry), modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.home_remove, c.displayName),
                        tint = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
