package com.arn.scrobble.edits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.arn.scrobble.billing.LocalLicenseValidState
import com.arn.scrobble.db.RegexEdit
import com.arn.scrobble.icons.Block
import com.arn.scrobble.icons.Delete
import com.arn.scrobble.icons.DragHandle
import com.arn.scrobble.icons.FindReplace
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.icons.KeyboardArrowDown
import com.arn.scrobble.icons.KeyboardArrowUp
import com.arn.scrobble.icons.MatchCase
import com.arn.scrobble.icons.MoreVert
import com.arn.scrobble.icons.Public
import com.arn.scrobble.icons.Settings
import com.arn.scrobble.icons.Stop
import com.arn.scrobble.icons.SwipeLeftAlt
import com.arn.scrobble.icons.ToggleOff
import com.arn.scrobble.icons.ToggleOn
import com.arn.scrobble.navigation.PanoRoute
import com.arn.scrobble.pref.AppItem
import com.arn.scrobble.pref.AppListSaveType
import com.arn.scrobble.ui.AppIcon
import com.arn.scrobble.ui.ButtonWithIcon
import com.arn.scrobble.ui.DraggableItem
import com.arn.scrobble.ui.EmptyTextWithImportButtonOnTv
import com.arn.scrobble.ui.LabeledCheckbox
import com.arn.scrobble.ui.PanoDropdownMenu
import com.arn.scrobble.ui.PanoLazyColumn
import com.arn.scrobble.ui.backgroundForShimmer
import com.arn.scrobble.ui.dragContainer
import com.arn.scrobble.ui.panoContentPadding
import com.arn.scrobble.ui.rememberDragDropState
import com.arn.scrobble.ui.shapedClickable
import com.arn.scrobble.utils.LocaleUtils.format
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.collectAsStateWithInitialValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.charts_custom
import pano_scrobbler.composeapp.generated.resources.delete
import pano_scrobbler.composeapp.generated.resources.disable
import pano_scrobbler.composeapp.generated.resources.edit_drag_handle
import pano_scrobbler.composeapp.generated.resources.edit_max_patterns
import pano_scrobbler.composeapp.generated.resources.edit_presets
import pano_scrobbler.composeapp.generated.resources.edit_regex_test
import pano_scrobbler.composeapp.generated.resources.enable
import pano_scrobbler.composeapp.generated.resources.item_options
import pano_scrobbler.composeapp.generated.resources.move_down
import pano_scrobbler.composeapp.generated.resources.move_up
import pano_scrobbler.composeapp.generated.resources.num_apps
import pano_scrobbler.composeapp.generated.resources.regex_rules
import pano_scrobbler.composeapp.generated.resources.upto_n

@Composable
fun RegexEditsScreen(
    onNavigate: (PanoRoute) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RegexEditsVM = viewModel { RegexEditsVM() },
) {
    val regexEdits by viewModel.regexes.collectAsStateWithLifecycle()
    var regexEditsReordered by remember { mutableStateOf(regexEdits) }
    val idxToSerialNumbers by remember(regexEditsReordered) {
        var n = 1
        mutableStateOf(regexEdits.map { if (it.enabled) n++ else null })
    }

    val presetsWithNumber by PlatformStuff.mainPrefs.data.collectAsStateWithInitialValue { p ->
        val presetsEnabled = p.regexPresets

        RegexPresets.filteredPresets.map {
            val number = when (it.name) {
                in presetsEnabled if it in RegexPresets.hasSettings ->
                    (p.getRegexPresetApps(it) intersect p.allowedPackages).size +
                            (RegexPresets.hostnameForPreset(it)?.let { 1 } ?: 0)

                in presetsEnabled -> 1
                else -> 0
            }

            it to number
        }
    }
    val isLicenseValid = LocalLicenseValidState.current
    val maxPatterns = if (isLicenseValid) Stuff.MAX_PATTERNS_HIGH else Stuff.MAX_PATTERNS
    val scope = rememberCoroutineScope()
    val nonRegexItemsCount = RegexPresets.filteredPresets.size +
            1 + 1 // presets_header, custom_header

    val listState = rememberLazyListState()
    val onDragEnd = {
        regexEditsReordered.mapIndexed { index, regex ->
            regex.copy(order = index)
        }.let { viewModel.upsertAll(it) }
    }
    val onMoveItem: (Int, Int) -> Unit = { fromIndex, toIndex ->
        if (!(fromIndex == toIndex || fromIndex < 0 || toIndex < 0 || fromIndex >= regexEditsReordered.size || toIndex >= regexEditsReordered.size)) {
            regexEditsReordered = regexEditsReordered.toMutableList()
                .apply { add(toIndex, removeAt(fromIndex)) }
        }
    }

    val dragDropState = rememberDragDropState(
        listState,
        onDragEnd = onDragEnd
    ) { fromIndex, toIndex ->
        onMoveItem(fromIndex - nonRegexItemsCount, toIndex - nonRegexItemsCount)
    }

    LaunchedEffect(regexEdits) {
        regexEditsReordered = regexEdits
    }

    PanoLazyColumn(
        state = listState,
        contentPadding = panoContentPadding(mayHaveBottomFab = true),
        modifier = modifier.dragContainer(dragDropState),
    ) {
        item(key = "presets_header") {
            Text(
                text = stringResource(Res.string.edit_presets),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )
        }

        items(presetsWithNumber, key = { it.first }) { [preset, number] ->
            PresetItem(
                preset = preset,
                number = number,
                onToggle = { isChecked ->
                    viewModel.updatePreset(preset, isChecked)
                },
                onNavigateSettings = if (preset in RegexPresets.hasSettings) {
                    {
                        scope.launch {
                            val p = PlatformStuff.mainPrefs.data.first()

                            onNavigate(
                                PanoRoute.AppList(
                                    isSingleSelect = false,
                                    saveType = AppListSaveType.RegexPresetApps(preset),
                                    preSelectedPackages = (p.getRegexPresetApps(preset) intersect p.allowedPackages).toList(),
                                    packagesOverride = p.allowedPackages.toList()
                                )
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
            )
        }

        item(key = "custom_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(Res.string.charts_custom),
                    style = MaterialTheme.typography.titleLarge,
                )

                Text(
                    text = "•",
                    style = MaterialTheme.typography.titleLarge,
                )

                val maxPatternsText = if (regexEdits.size >= maxPatterns)
                    stringResource(Res.string.edit_max_patterns, maxPatterns)
                else
                    stringResource(Res.string.upto_n, maxPatterns)

                if (isLicenseValid)
                    Text(
                        maxPatternsText,
                        style = MaterialTheme.typography.titleMedium,
                    )
                else
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            onNavigate(PanoRoute.Billing)
                        },
                    ) {
                        Text(maxPatternsText)
                    }

                if (!PlatformStuff.isTv) {
                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                    )

                    OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            onNavigate(PanoRoute.RegexEditsTest)
                        },
                    ) {
                        Text(text = stringResource(Res.string.edit_regex_test))
                    }
                }
            }
        }

        if (regexEdits.isEmpty()) {
            item(key = "no_custom_regexes") {
                EmptyTextWithImportButtonOnTv(
                    visible = true,
                    text = stringResource(Res.string.regex_rules) + ": " + 0,
                    onButtonClick = {
                        onNavigate(PanoRoute.Import)
                    },
                    modifier = Modifier
                        .padding(24.dp)
                )
            }
        }

        itemsIndexed(regexEdits, key = { _, item -> item._id }) { index, item ->
            DraggableItem(dragDropState, index + nonRegexItemsCount) { dragHandleModifier ->
                RegexEditItem(
                    regexEdit = item,
                    serialNumber = idxToSerialNumbers.getOrNull(index),
                    onItemClick = {
                        onNavigate(PanoRoute.RegexEditsAdd(it))
                    },
                    canMoveUp = (index + nonRegexItemsCount) > 0,
                    canMoveDown = index < regexEdits.size - 1,
                    onKeypressMoveItem = onMoveItem,
                    onItemDelete = { viewModel.delete(it) },
                    onItemToggle = { regexEdit, isEnabled ->
                        viewModel.upsertAll(
                            listOf(regexEdit.copy(enabled = isEnabled))
                        )
                    },
                    dragHandleModifier = dragHandleModifier
                )
            }
        }
    }
}

@Composable
private fun PresetItem(
    preset: RegexPreset,
    number: Int,
    onToggle: (Boolean) -> Unit,
    onNavigateSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        LabeledCheckbox(
            checked = number > 0,
            onCheckedChange = {
                onToggle(it)
                if (it && onNavigateSettings != null)
                    onNavigateSettings()
            },
            text = RegexPresets.getString(preset),
            modifier = Modifier.weight(1f)
        )

        if (onNavigateSettings != null) {
            ButtonWithIcon(
                icon = Icons.Settings,
                enabled = number > 0,
                onClick = onNavigateSettings,
                text = pluralStringResource(
                    Res.plurals.num_apps,
                    number,
                    number
                ),
            )
        }
    }
}

@Composable
private fun RegexEditItem(
    regexEdit: RegexEdit,
    serialNumber: Int?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onKeypressMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onItemClick: (RegexEdit) -> Unit,
    onItemDelete: (RegexEdit) -> Unit,
    onItemToggle: (RegexEdit, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier,
    forShimmer: Boolean = false,
) {
    val modifierIcons = getModifierIcons(regexEdit)
    var dropdownShown by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .alpha(
                if (regexEdit.enabled) 1f else 0.5f
            )
            .padding(vertical = 4.dp)
    ) {

        if (!PlatformStuff.isTv) {
            Icon(
                imageVector = Icons.DragHandle,
                contentDescription = stringResource(Res.string.edit_drag_handle),
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .padding(8.dp)
                    .then(dragHandleModifier)
            )
        } else {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.OutlinedLeadingButton(
                        enabled = canMoveUp,
                        onClick = {
                            onKeypressMoveItem(regexEdit.order, regexEdit.order - 1)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.KeyboardArrowUp,
                            contentDescription = stringResource(Res.string.move_up),
                        )
                    }
                },
                trailingButton = {
                    SplitButtonDefaults.OutlinedTrailingButton(
                        enabled = canMoveDown,
                        onCheckedChange = {
                            onKeypressMoveItem(regexEdit.order, regexEdit.order + 1)
                        },
                        checked = false,
                    ) {
                        Icon(
                            imageVector = Icons.KeyboardArrowDown,
                            contentDescription = stringResource(Res.string.move_down),
                        )
                    }
                },
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .shapedClickable(clickableAdded = !forShimmer) { onItemClick(regexEdit) }
                .padding(8.dp)
                .backgroundForShimmer(forShimmer)
        ) {
            val title = serialNumber?.format()?.let { "$it. ${regexEdit.name}" } ?: regexEdit.name

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(top = 4.dp)
            ) {
                modifierIcons.forEach { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                regexEdit.appIds.forEach {
                    AppIcon(
                        AppItem(it, PlatformStuff.loadApplicationLabel(it)),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        OutlinedIconToggleButton(
            checked = dropdownShown,
            onCheckedChange = { dropdownShown = it },
            enabled = !forShimmer,
            shapes = IconButtonDefaults.toggleableShapes(),
            border = null
        ) {
            Icon(
                imageVector = Icons.MoreVert,
                contentDescription = stringResource(Res.string.item_options),
            )

            PanoDropdownMenu(
                expanded = dropdownShown,
                onDismissRequest = { dropdownShown = false },
            ) {
                item(
                    text = {
                        Text(
                            stringResource(
                                if (regexEdit.enabled)
                                    Res.string.disable
                                else
                                    Res.string.enable,
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (!regexEdit.enabled)
                                Icons.ToggleOff
                            else
                                Icons.ToggleOn,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        dropdownShown = false
                        onItemToggle(regexEdit, !regexEdit.enabled)
                    },
                )

                item(
                    text = {
                        Text(
                            stringResource(Res.string.delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    onClick = {
                        dropdownShown = false
                        onItemDelete(regexEdit)
                    },
                )
            }
        }
    }
}

@Composable
private fun getModifierIcons(regexEdit: RegexEdit): List<ImageVector> {
    val m = mutableListOf<ImageVector>()

    m += if (regexEdit.continueMatching && regexEdit.blockPlayerAction == null)
        Icons.KeyboardArrowDown
    else
        Icons.Stop

    if (!regexEdit.enabled) m += Icons.ToggleOff

    m += if (regexEdit.blockPlayerAction != null) Icons.Block
    else if (regexEdit.replacement == null) Icons.SwipeLeftAlt
    else Icons.FindReplace

    if (regexEdit.caseSensitive) m += Icons.MatchCase
    if (regexEdit.replacement?.replaceAll == true) m += Icons.Public

    return m
}