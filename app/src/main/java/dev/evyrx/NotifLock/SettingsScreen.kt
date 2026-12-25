@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    settings: UiSettings,
    onBack: () -> Unit,
    onMode: (Int) -> Unit,
    onPureBlack: (Boolean) -> Unit,
    onDynamic: (Boolean) -> Unit,
    onPalette: (Int) -> Unit,
    onCustomColor: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onDiagnostics: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(stringResource(R.string.settings_title), onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Group(
                    stringResource(R.string.settings_group_appearance),
                    buildList<@Composable (Shape) -> Unit> {
                        add { shape ->
                            SegmentRow(shape) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
                                    ChoiceSegments(
                                        options = listOf(
                                            stringResource(R.string.theme_system),
                                            stringResource(R.string.theme_light),
                                            stringResource(R.string.theme_dark),
                                        ),
                                        selected = settings.mode,
                                        onSelect = onMode,
                                        modifier = Modifier.padding(top = 12.dp),
                                    )
                                }
                            }
                        }
                        add { shape ->
                            SwitchRow(
                                shape,
                                stringResource(R.string.settings_pure_black),
                                stringResource(R.string.settings_pure_black_summary),
                                settings.pureBlack,
                                onPureBlack,
                            )
                        }
                        add { shape ->
                            SwitchRow(
                                shape,
                                stringResource(R.string.settings_material_you),
                                stringResource(R.string.settings_material_you_summary),
                                settings.dynamic,
                                onDynamic,
                            )
                        }
                        if (!settings.dynamic) {
                            add { shape -> PaletteRow(shape, settings, onPalette, onCustomColor) }
                        }
                    },
                )
                Group(
                    stringResource(R.string.settings_group_language),
                    listOf<@Composable (Shape) -> Unit>({ shape ->
                        InfoRow(
                            shape,
                            stringResource(R.string.settings_language),
                            currentLanguage(context),
                        ) { openLanguageSettings(context) }
                    }),
                )
                Group(
                    stringResource(R.string.settings_group_list),
                    listOf<@Composable (Shape) -> Unit>(
                        { shape ->
                            InfoRow(
                                shape,
                                stringResource(R.string.settings_export),
                                stringResource(R.string.settings_export_summary),
                                onExport,
                            )
                        },
                        { shape ->
                            InfoRow(
                                shape,
                                stringResource(R.string.settings_import),
                                stringResource(R.string.settings_import_summary),
                                onImport,
                            )
                        },
                    ),
                )
                Group(
                    stringResource(R.string.settings_group_about),
                    listOf<@Composable (Shape) -> Unit>(
                        { shape ->
                            InfoRow(
                                shape,
                                stringResource(R.string.settings_diagnostics),
                                stringResource(R.string.settings_diagnostics_summary),
                                onDiagnostics,
                            )
                        },
                        { shape ->
                            InfoRow(
                                shape,
                                stringResource(R.string.settings_about),
                                BuildConfig.VERSION_NAME,
                                onAbout,
                            )
                        },
                    ),
                )
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun Group(title: String, rows: List<@Composable (Shape) -> Unit>) {
    SectionTitle(title)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rows.forEachIndexed { i, row -> row(segmentShape(i, rows.size)) }
    }
}

@Composable
private fun SwitchRow(shape: Shape, title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SegmentRow(shape, onClick = { onChange(!checked) }) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun InfoRow(shape: Shape, title: String, summary: String, onClick: () -> Unit) {
    SegmentRow(shape, onClick = onClick) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PaletteRow(shape: Shape, settings: UiSettings, onPalette: (Int) -> Unit, onCustom: () -> Unit) {
    SegmentRow(shape) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_palette), style = MaterialTheme.typography.bodyLarge)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Palettes.list.forEachIndexed { i, p ->
                    Swatch(Palettes.swatch(p), selected = settings.palette == i, name = stringResource(p.nameRes)) {
                        onPalette(i)
                    }
                }
                val custom = settings.palette == Palettes.CUSTOM
                Swatch(
                    if (custom) Color(settings.customColor) else Color.Transparent,
                    selected = custom,
                    name = stringResource(R.string.settings_custom_color),
                    custom = !custom,
                    onClick = onCustom,
                )
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, name: String, custom: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (custom) cs.surfaceContainerHighest else color)
            .clickable(onClickLabel = name, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = name,
                tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(22.dp),
            )
        } else if (custom) {
            Icon(Icons.Rounded.Add, contentDescription = name, tint = cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
    }
}

/** The name of the app's language, or "System default" when none is chosen for this app. */
private fun currentLanguage(context: Context): String {
    val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
    if (locales.isEmpty) return context.getString(R.string.language_system)
    val l = locales[0]
    val name = l.getDisplayName(l)
    return if (name.isEmpty()) l.toLanguageTag() else name.replaceFirstChar { it.titlecase(l) }
}

private fun openLanguageSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: RuntimeException) {
        // No language screen on this ROM; the language then follows the system.
    }
}
