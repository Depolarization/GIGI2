// 卡池筛选面板（V61）：头部固定「筛选 + 清除 + X」，主体滚动，无底部按钮。
// 同一维度多选（OR），跨维度 AND；每个维度都有「不限」chip，选中即清空该维度。
// 角色：元素 / 武器 / 阵营（后两者来自图鉴 ext，加载失败时隐藏）；行动牌：类型 / 标签 / 花费。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_close
import com.gigi.tcg.shared.generated.deckbuilder_filter
import com.gigi.tcg.shared.generated.deckbuilder_filter_all
import com.gigi.tcg.shared.generated.deckbuilder_filter_camp
import com.gigi.tcg.shared.generated.deckbuilder_filter_clear
import com.gigi.tcg.shared.generated.deckbuilder_filter_cost
import com.gigi.tcg.shared.generated.deckbuilder_filter_element
import com.gigi.tcg.shared.generated.deckbuilder_filter_only_selected
import com.gigi.tcg.shared.generated.deckbuilder_filter_tag
import com.gigi.tcg.shared.generated.deckbuilder_filter_type
import com.gigi.tcg.shared.generated.deckbuilder_filter_weapon
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DeckFilterSheet(
    state: DeckBuilderUiState,
    showingRoles: Boolean,
    onToggleElement: (Int) -> Unit,
    onClearElements: () -> Unit,
    onToggleWeapon: (String) -> Unit,
    onClearWeapons: () -> Unit,
    onToggleCamp: (String) -> Unit,
    onClearCamps: () -> Unit,
    onToggleType: (Int) -> Unit,
    onClearTypes: () -> Unit,
    onToggleTag: (Int) -> Unit,
    onClearTags: () -> Unit,
    onToggleCost: (Int) -> Unit,
    onClearCosts: () -> Unit,
    onOnlySelected: (Boolean) -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasFilter = if (showingRoles) state.hasRoleFilter else state.hasActionFilter
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // 内容限高 0.8 倍可用高；宽上限 560dp 后居中，超宽屏不贴边、窄屏手机不受压缩；主体滚动保留
            Column(
                modifier = Modifier
                    // 顺序要紧：widthIn 在外、fillMaxWidth 在内（先夹到 560，再填满这 560）；
                    // 反过来写 minWidth 已是父宽，上限会被 Constraints 夹回去而不生效
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.8f)
                    .align(Alignment.TopCenter),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.deckbuilder_filter),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClearFilters, enabled = hasFilter) {
                    Icon(
                        imageVector = Icons.Outlined.FilterAltOff,
                        contentDescription = stringResource(Res.string.deckbuilder_filter_clear),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(Res.string.action_close),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                if (showingRoles) {
                    MultiFilterSection(
                        titleRes = Res.string.deckbuilder_filter_element,
                        options = ELEMENT_FILTER_OPTIONS,
                        selected = state.elementFilters,
                        onToggle = { id -> id?.let(onToggleElement) },
                        onClear = onClearElements,
                    )
                    val roleMeta = state.roleWikiMeta
                    if (roleMeta.isNotEmpty()) {
                        MultiTextFilterSection(
                            titleRes = Res.string.deckbuilder_filter_weapon,
                            options = WEAPON_FILTER_OPTIONS,
                            selected = state.weaponFilters,
                            available = roleMeta.values.mapNotNull { it.weapon }.toSet(),
                            onToggle = onToggleWeapon,
                            onClear = onClearWeapons,
                        )
                        MultiTextFilterSection(
                            titleRes = Res.string.deckbuilder_filter_camp,
                            options = CAMP_FILTER_OPTIONS,
                            selected = state.campFilters,
                            available = roleMeta.values.mapNotNull { it.camp }.toSet(),
                            onToggle = onToggleCamp,
                            onClear = onClearCamps,
                        )
                    }
                } else {
                    MultiFilterSection(
                        titleRes = Res.string.deckbuilder_filter_type,
                        options = TYPE_FILTER_OPTIONS,
                        selected = state.typeFilters,
                        onToggle = { id -> id?.let(onToggleType) },
                        onClear = onClearTypes,
                    )
                    MultiFilterSection(
                        titleRes = Res.string.deckbuilder_filter_tag,
                        options = TAG_FILTER_OPTIONS,
                        selected = state.tagFilters,
                        onToggle = { id -> id?.let(onToggleTag) },
                        onClear = onClearTags,
                    )
                    MultiCostFilterSection(
                        selected = state.costFilters,
                        onToggle = onToggleCost,
                        onClear = onClearCosts,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onOnlySelected(
                                if (showingRoles) !state.roleOnlySelected else !state.actionOnlySelected,
                            )
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.deckbuilder_filter_only_selected),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = if (showingRoles) state.roleOnlySelected else state.actionOnlySelected,
                        onCheckedChange = onOnlySelected,
                    )
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiFilterSection(
    titleRes: StringResource,
    options: List<PoolFilterOption>,
    selected: Set<Int>,
    onToggle: (Int?) -> Unit,
    onClear: () -> Unit,
) {
    FilterSectionShell(titleRes) {
        options.forEach { option ->
            val isAll = option.id == null
            FilterChip(
                selected = if (isAll) selected.isEmpty() else option.id in selected,
                onClick = { if (isAll) onClear() else onToggle(option.id) },
                label = { Text(stringResource(option.labelRes)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiTextFilterSection(
    titleRes: StringResource,
    options: List<TextFilterOption>,
    selected: Set<String>,
    available: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
) {
    val visible = options.filter { it.value in available }
    if (visible.isEmpty()) return
    FilterSectionShell(titleRes) {
        FilterChip(
            selected = selected.isEmpty(),
            onClick = onClear,
            label = { Text(stringResource(Res.string.deckbuilder_filter_all)) },
        )
        visible.forEach { option ->
            FilterChip(
                selected = option.value in selected,
                onClick = { onToggle(option.value) },
                label = { Text(stringResource(option.labelRes)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiCostFilterSection(
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    onClear: () -> Unit,
) {
    FilterSectionShell(Res.string.deckbuilder_filter_cost) {
        FilterChip(
            selected = selected.isEmpty(),
            onClick = onClear,
            label = { Text(stringResource(Res.string.deckbuilder_filter_all)) },
        )
        COST_FILTER_IDS.filterNotNull().forEach { id ->
            FilterChip(
                selected = id in selected,
                onClick = { onToggle(id) },
                label = { Text(costFilterLabel(id)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSectionShell(
    titleRes: StringResource,
    chips: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            chips()
        }
    }
}
