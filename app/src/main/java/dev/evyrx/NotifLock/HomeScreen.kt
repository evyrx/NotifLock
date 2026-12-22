@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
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
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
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

private fun buildGroups(context: Context, channels: List<ProtectedChannel>): List<AppGroup> {
    val pm = context.packageManager
    val me = Process.myUid() / 100000
    return channels
        .groupBy { it.user to it.packageName }
        .map { (key, list) ->
            val (user, pkg) = key
            var label = pkg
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
    listState: LazyListState,
    pending: Map<String, Boolean>,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    onOpenApp: (user: Int, packageName: String) -> Unit,
    onRemove: (ProtectedChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val groups = remember(state.channels) { buildGroups(context, state.channels) }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            item(key = "header") { HomeHeader(onSettings) }
            item(key = "status") {
                StatusCard(
                    state.status,
                    onRetry,
                    onDetails,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                )
            }
            if (groups.isEmpty()) {
                if (state.status is ModuleStatus.Active) item(key = "empty") { EmptyCard() }
            } else {
                item(key = "section") { SectionTitle(stringResource(R.string.home_section_protected)) }
                for (g in groups) {
                    item(key = "app:${g.user}:${g.packageName}") {
                        AppGroupCard(g, pending, onOpenApp, onRemove)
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
            .padding(start = 24.dp, end = 16.dp, top = 20.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = cs.primary,
            )
            Text(
                stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurfaceVariant,
            )
        }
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
            body = stringResource(R.string.status_active_body, status.version)
            badge = true
            container = cs.primaryContainer
            content = cs.onPrimaryContainer
        }
        ModuleStatus.NoResponse -> {
            title = stringResource(R.string.status_no_response_title)
            body = stringResource(R.string.status_no_response_body)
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
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(badge, content.copy(alpha = 0.18f), size = 56.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (retry) TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
                    if (status != ModuleStatus.Checking) {
                        TextButton(onClick = onDetails) { Text(stringResource(R.string.status_details)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCard() {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .background(cs.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShapedIcon(
            Icons.Rounded.Notifications,
            cs.primaryContainer,
            cs.onPrimaryContainer,
            size = 80.dp,
            shape = MaterialShapes.Cookie9Sided.toShape(),
        )
        Text(
            stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** One app: a header row that opens its channels, then one row per protected channel with a remove button. */
@Composable
private fun AppGroupCard(
    g: AppGroup,
    pending: Map<String, Boolean>,
    onOpenApp: (Int, String) -> Unit,
    onRemove: (ProtectedChannel) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val count = 1 + g.channels.size
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SegmentRow(segmentShape(0, count), onClick = { onOpenApp(g.user, g.packageName) }) {
            AppIcon(g.packageName, g.user, 44.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    g.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val where = when {
                    g.user != Process.myUid() / 100000 -> stringResource(R.string.home_user, g.user) + " · " + g.packageName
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
