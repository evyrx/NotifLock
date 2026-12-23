@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserManager
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Corner shape for item [index] of [count] in a group that looks cut from one block: big outer corners on
 * the first and last item, small corners between neighbours.
 */
fun segmentShape(index: Int, count: Int, big: Dp = 28.dp, small: Dp = 6.dp): Shape {
    val top = if (index == 0) big else small
    val bottom = if (index == count - 1) big else small
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .semantics { heading() }
            .padding(start = 24.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** One row of a joined group; clickable when [onClick] is set. */
@Composable
fun SegmentRow(
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable RowScope.() -> Unit,
) {
    val rowModifier = modifier.fillMaxWidth()
    val inner: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            modifier = rowModifier.pressScale(source),
            shape = shape,
            color = color,
            interactionSource = source,
            content = inner,
        )
    } else {
        Surface(modifier = rowModifier, shape = shape, color = color, content = inner)
    }
}

/** A rounded badge that holds an icon. */
@Composable
fun ShapedIcon(
    icon: ImageVector,
    background: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(16.dp),
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

private fun Drawable.toImageBitmap(px: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, px, px)
    draw(canvas)
    return bitmap.asImageBitmap()
}

private val iconCache = LruCache<String, ImageBitmap>(200)

/** The icon of an app of this user, or the launcher icon of an app of a work or other profile; null if neither is available. */
private fun loadIcon(context: Context, packageName: String, user: Int, px: Int): ImageBitmap? = runCatching {
    if (user == Process.myUid() / 100000) {
        context.packageManager.getApplicationIcon(packageName).toImageBitmap(px)
    } else {
        // UserHandle.of is not public; the handles of this user's profiles are, and their hash code is the user id.
        val handle = context.getSystemService(UserManager::class.java)
            ?.userProfiles?.firstOrNull { it.hashCode() == user }
        if (handle == null) {
            null
        } else {
            context.getSystemService(LauncherApps::class.java)
                ?.getActivityList(packageName, handle)
                ?.firstOrNull()
                ?.getBadgedIcon(0)
                ?.toImageBitmap(px)
        }
    }
}.getOrNull()

/** The icon of an app; a bell badge when there is none. Icons are cached, so scrolling does not decode them again. */
@Composable
fun AppIcon(packageName: String, user: Int, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val key = "$user|$packageName|$px"
    // The state outlives a change of key, so the value is always set: a row reused for another profile
    // must not keep the icon of the first one.
    val icon by produceState<ImageBitmap?>(iconCache.get(key), key) {
        value = iconCache.get(key) ?: withContext(Dispatchers.Default) {
            loadIcon(context, packageName, user, px)
        }?.also { iconCache.put(key, it) }
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = modifier.size(size))
    } else {
        ShapedIcon(
            Icons.Rounded.Notifications,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            modifier,
            size,
        )
    }
}

/** "Main profile", "Work profile" or "Profile 12". */
@Composable
fun profileName(user: Int, kinds: Map<Int, Int>): String = when {
    kinds[user] == UserKind.WORK -> stringResource(R.string.profile_work)
    user == 0 -> stringResource(R.string.profile_main)
    else -> stringResource(R.string.profile_other, user)
}

/** The Material "sort" icon: three bars that get shorter. The core icon set does not include it. */
val SortIcon: ImageVector by lazy {
    materialIcon(name = "Rounded.Sort") {
        materialPath {
            moveTo(3f, 18f)
            horizontalLineToRelative(6f)
            verticalLineToRelative(-2f)
            horizontalLineTo(3f)
            verticalLineToRelative(2f)
            close()
            moveTo(3f, 6f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(18f)
            verticalLineTo(6f)
            horizontalLineTo(3f)
            close()
            moveTo(3f, 13f)
            horizontalLineToRelative(12f)
            verticalLineToRelative(-2f)
            horizontalLineTo(3f)
            verticalLineToRelative(2f)
            close()
        }
    }
}

/** One joined row of choices where exactly one is selected. */
@Composable
fun ChoiceSegments(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) { Text(label, maxLines = 1) }
        }
    }
}

// ---------------------------------------------------------------------- status icon

/**
 * The icon of the status card: a bell. While the module works the bell swings left and right a few
 * times, slowly, then rests, then rings again. Checking shows a quiet bell, a problem a warning sign.
 */
@Composable
fun StatusBell(state: Boolean?, tint: Color, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val swing = remember { Animatable(0f) }
    val ringing = state == true && animationsOn()
    LaunchedEffect(ringing) {
        if (ringing) {
            delay(400)
            while (true) {
                for (angle in floatArrayOf(-16f, 16f, -11f, 7f, -3f, 0f)) {
                    swing.animateTo(angle, tween(420, easing = FastOutSlowInEasing))
                }
                delay(1800)
            }
        } else {
            swing.animateTo(0f, tween(200))
        }
    }
    Icon(
        if (state == false) Icons.Rounded.Warning else Icons.Rounded.Notifications,
        contentDescription = null,
        tint = if (state == null) tint.copy(alpha = 0.6f) else tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                rotationZ = swing.value
                // The bell hangs from its top, so it turns around a point near the top edge.
                transformOrigin = TransformOrigin(0.5f, 0.12f)
            },
    )
}

// ---------------------------------------------------------------------- page chrome

/** Header of a page on top of the home screen: back button, title, and optional extra content below. */
@Composable
fun PageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .background(cs.surfaceContainer, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
    ) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = cs.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .weight(1f)
                    .semantics { heading() },
            )
        }
        content()
    }
}

/** Slim bar of an app's page: back button, icon, name, and package (and profile) in one row. */
@Composable
fun AppBar(
    label: String,
    subtitle: String,
    packageName: String,
    user: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .background(cs.surfaceContainer, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .statusBarsPadding()
            .padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back))
        }
        AppIcon(packageName, user, 40.dp, Modifier.padding(start = 12.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Grey placeholder rows that pulse while a list loads, so the page keeps its shape instead of jumping. */
@Composable
fun SkeletonList(rows: Int, modifier: Modifier = Modifier, icon: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val alpha = pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "skeleton alpha",
    )
    Column(
        modifier
            .fillMaxWidth()
            .padding(16.dp)
            .graphicsLayer { this.alpha = alpha.value },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(rows) { i ->
            SegmentRow(segmentShape(i, rows)) {
                if (icon) Box(Modifier.size(40.dp).background(cs.surfaceContainerHighest, CircleShape))
                Column(Modifier.weight(1f).padding(start = if (icon) 16.dp else 0.dp)) {
                    Box(Modifier.fillMaxWidth(0.5f).height(14.dp).background(cs.surfaceContainerHighest, RoundedCornerShape(7.dp)))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.8f).height(10.dp).background(cs.surfaceContainerHighest, RoundedCornerShape(5.dp)))
                }
            }
        }
    }
}

/** Centered text with an optional button: the empty and failed states of a list. */
@Composable
fun CenterMessage(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null) {
            FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(actionLabel) }
        }
    }
}

/** Switch with a check mark in the thumb when on. */
@Composable
fun ProtectSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}
