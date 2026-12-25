@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow

/** The sort choices in the order the menu lists them. */
private val sortChoices: List<Pair<Int, Int>> = listOf(
    AppSort.NAME_ASC to R.string.picker_sort_name_asc,
    AppSort.NAME_DESC to R.string.picker_sort_name_desc,
    AppSort.SIZE_ASC to R.string.picker_sort_size_asc,
    AppSort.SIZE_DESC to R.string.picker_sort_size_desc,
    AppSort.INSTALLED to R.string.picker_sort_installed,
    AppSort.UPDATED to R.string.picker_sort_updated,
)

@Composable
fun PickerScreen(
    users: List<Int>,
    kinds: Map<Int, Int>,
    selectedUser: Int,
    apps: Load<List<AppRef>>,
    initialQuery: String,
    sort: Int,
    showSystem: Boolean,
    listState: LazyListState,
    scrollToTop: Flow<Unit>,
    onBack: () -> Unit,
    onUser: (Int) -> Unit,
    onQuery: (String) -> Unit,
    onSort: (Int) -> Unit,
    onShowSystem: (Boolean) -> Unit,
    onPick: (user: Int, app: AppRef) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The text is kept here while typing; the view model only gets a copy for filtering.
    var text by rememberSaveable { mutableStateOf(initialQuery) }
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(scrollToTop) { scrollToTop.collect { listState.scrollToItem(0) } }
    val revision = (apps as? Load.Done)?.revision
    val shownRevision = rememberSaveable { intArrayOf(revision ?: 0) }
    if (revision != null && revision != shownRevision[0]) {
        shownRevision[0] = revision
        listState.requestScrollToItem(0)
    }

    Surface(modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(stringResource(R.string.picker_title), onBack) {
                Row(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = text,
                        onValueChange = {
                            text = it
                            onQuery(it)
                        },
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
                        modifier = Modifier.weight(1f),
                    )
                    SortButton(sort, showSystem, onSort, onShowSystem)
                }
                if (users.size > 1) {
                    Row(
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (user in users) {
                            val selected = user == selectedUser
                            FilterChip(
                                selected = selected,
                                onClick = { onUser(user) },
                                label = { Text(profileName(user, kinds), maxLines = 1) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            when (apps) {
                Load.Loading -> SkeletonList(rows = 8)
                Load.Failed -> CenterMessage(
                    stringResource(R.string.picker_error),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = onRetry,
                )
                is Load.Done -> {
                    if (apps.value.isEmpty()) {
                        CenterMessage(stringResource(R.string.picker_empty))
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 16.dp,
                                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(
                                apps.value,
                                key = { _, app -> app.packageName },
                                contentType = { _, _ -> "app" },
                            ) { i, app ->
                                val extra = when (sort) {
                                    AppSort.SIZE_ASC, AppSort.SIZE_DESC ->
                                        Formatter.formatShortFileSize(context, app.size)
                                    AppSort.INSTALLED -> shortDate(context, app.installed)
                                    AppSort.UPDATED -> shortDate(context, app.updated)
                                    else -> null
                                }
                                SegmentRow(
                                    segmentShape(i, apps.value.size),
                                    modifier = Modifier.animateItem().staggerIn(i, listState),
                                    onClick = {
                                        focus.clearFocus()
                                        onPick(apps.user, app)
                                    },
                                ) {
                                    // The rows can still be those of the previous profile for a moment.
                                    AppIcon(app.packageName, apps.user, 40.dp)
                                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                        Text(
                                            app.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            if (extra != null) "$extra · ${app.packageName}" else app.packageName,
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

private fun shortDate(context: android.content.Context, millis: Long): String? =
    if (millis <= 0) {
        null
    } else {
        DateUtils.formatDateTime(
            context,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
        )
    }

/** The square button next to the search field. Its menu holds the sort order and the system apps switch. */
@Composable
private fun SortButton(
    sort: Int,
    showSystem: Boolean,
    onSort: (Int) -> Unit,
    onShowSystem: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val changed = sort != AppSort.NAME_ASC || showSystem
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerHighest,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                BadgedBox(badge = { if (changed) Badge() }) {
                    Icon(SortIcon, contentDescription = stringResource(R.string.picker_filter))
                }
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(0.dp, 4.dp),
            shape = RoundedCornerShape(20.dp),
        ) {
            for ((value, label) in sortChoices) {
                SortItem(label, selected = sort == value) {
                    onSort(value)
                    open = false
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 12.dp))
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.picker_system))
                        Text(
                            stringResource(R.string.picker_system_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                },
                onClick = { onShowSystem(!showSystem) },
                trailingIcon = { Switch(checked = showSystem, onCheckedChange = null) },
            )
        }
    }
}

@Composable
private fun SortItem(@StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = onClick,
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null) }
        } else {
            null
        },
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) cs.surfaceContainerHighest else Color.Transparent),
    )
}

@Composable
fun ChannelsScreen(
    user: Int,
    packageName: String,
    label: String,
    subtitle: String,
    channels: Load<List<ChannelRef>>,
    protectedEntries: Set<String>,
    pending: Map<String, Boolean>,
    onBack: () -> Unit,
    onToggle: (ChannelRef, Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val channelsState = rememberLazyListState()
    Surface(modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize()) {
            AppBar(label, subtitle, packageName, user, onBack)
            when (channels) {
                Load.Loading -> SkeletonList(rows = 4, icon = false)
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
                            state = channelsState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            // No key: a channel may have any id, so a text key here could collide.
                            item {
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
                                    modifier = Modifier.staggerIn(i, channelsState),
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
