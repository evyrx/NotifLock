@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun PickerScreen(
    users: List<Int>,
    currentUser: Int,
    selectedUser: Int,
    apps: Load<List<AppRef>>,
    onBack: () -> Unit,
    onUser: (Int) -> Unit,
    onPick: (AppRef) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(stringResource(R.string.picker_title), onBack) {
                if (users.size > 1) {
                    ChoiceSegments(
                        options = users.map { userLabel(it, currentUser) },
                        selected = users.indexOf(selectedUser).coerceAtLeast(0),
                        onSelect = { onUser(users[it]) },
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                    )
                }
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.picker_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHighest,
                        unfocusedContainerColor = cs.surfaceContainerHighest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                )
            }
            when (apps) {
                Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                Load.Failed -> CenterMessage(
                    stringResource(R.string.picker_error),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRetry,
                )
                is Load.Done -> {
                    val q = query.trim().lowercase()
                    val shown = remember(apps, q) {
                        if (q.isEmpty()) {
                            apps.value
                        } else {
                            apps.value.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                        }
                    }
                    if (shown.isEmpty()) {
                        CenterMessage(stringResource(R.string.picker_empty))
                    } else {
                        LazyColumn(
                            Modifier
                                .fillMaxSize()
                                .imePadding(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 16.dp,
                                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(shown, key = { _, app -> app.packageName }) { i, app ->
                                SegmentRow(
                                    segmentShape(i, shown.size),
                                    onClick = {
                                        focus.clearFocus()
                                        onPick(app)
                                    },
                                ) {
                                    AppIcon(app.packageName, selectedUser, 40.dp)
                                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                        Text(
                                            app.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun userLabel(user: Int, currentUser: Int): String =
    if (user == currentUser) stringResource(R.string.picker_this_user) else stringResource(R.string.home_user, user)

@Composable
fun ChannelsScreen(
    user: Int,
    packageName: String,
    label: String,
    channels: Load<List<ChannelRef>>,
    protectedEntries: Set<String>,
    pending: Map<String, Boolean>,
    onBack: () -> Unit,
    onToggle: (ChannelRef, Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(label, onBack) {
                androidx.compose.foundation.layout.Row(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(packageName, user, 56.dp)
                    Text(
                        packageName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }
            when (channels) {
                Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                Load.Failed -> CenterMessage(
                    stringResource(R.string.channels_error),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRetry,
                )
                is Load.Done -> {
                    if (channels.value.isEmpty()) {
                        CenterMessage(stringResource(R.string.channels_empty))
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            item(key = "hint") {
                                Text(
                                    stringResource(R.string.channels_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
                                )
                            }
                            itemsIndexed(channels.value, key = { _, c -> c.id }) { i, c ->
                                val entry = Protocol.entry(user, packageName, c.id)
                                val checked = pending[entry] ?: protectedEntries.contains(entry)
                                SegmentRow(
                                    segmentShape(i, channels.value.size),
                                    onClick = if (pending.containsKey(entry)) null else ({ onToggle(c, !checked) }),
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(c.name, style = MaterialTheme.typography.bodyLarge)
                                        if (c.name != c.id) {
                                            Text(
                                                c.id,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    ProtectSwitch(checked, enabled = !pending.containsKey(entry)) { onToggle(c, it) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
