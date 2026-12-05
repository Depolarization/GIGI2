// 组牌器卡池（V58）：分段 Tab（角色牌 / 行动牌）+ 筛选下拉 + 卡面网格。
// 交互照 gitcg-tool、视觉沿用 GIGI：点角色 = 选中 / 取消；点行动牌 = +1，达上限再点清空；长按看详情（仅行动牌有 wiki 入口）。
// 卡池数据与筛选状态都在 ViewModel（DeckBuilderUiState）；本文件只做「筛 + 画」，筛选规则复用 domain 的纯函数。
// ⚠ 满员 / 满 30 张的格子只是**变淡**、仍可点：点下去由 ViewModel 给一条明确提示（静默无反应会被当成卡死）。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gigi.tcg.R
import com.gigi.tcg.domain.deck.CardsquareFilterIds
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.actionCount
import com.gigi.tcg.ui.screens.my.DeckCardShape
import com.gigi.tcg.ui.screens.my.stableItemKey

/** 角色池列数：角色卡是竖版大卡（160:275），一行 3 张与抽屉的角色槽同一节奏 */
private const val ROLE_POOL_COLUMNS = 3

/** 行动牌池列数：4 列在 1080px 宽下每张约 250px，卡名与 ×N 角标仍清晰 */
private const val ACTION_POOL_COLUMNS = 4

/** 下拉筛选项：[id] 为 null = 不限 */
internal data class PoolFilterOption(val id: Int?, @StringRes val labelRes: Int)

/**
 * 元素筛选项：官方 `role_element` 的 id（**301 冰 / 302 水 / 303 火 / 304 雷 / 305 岩 / 306 草 / 307 风**，
 * 2026-12-05 从 `common_conf` 实测；不要按元素习惯顺序猜）。
 */
internal val ELEMENT_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, R.string.deckbuilder_filter_all),
    PoolFilterOption(301, R.string.deckbuilder_element_ice),
    PoolFilterOption(302, R.string.deckbuilder_element_water),
    PoolFilterOption(303, R.string.deckbuilder_element_fire),
    PoolFilterOption(304, R.string.deckbuilder_element_electric),
    PoolFilterOption(305, R.string.deckbuilder_element_rock),
    PoolFilterOption(306, R.string.deckbuilder_element_grass),
    PoolFilterOption(307, R.string.deckbuilder_element_wind),
)

/** 类型筛选项：官方 `action_type`（2 装备 / 5 事件 / 6 支援） */
internal val TYPE_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, R.string.deckbuilder_filter_all),
    PoolFilterOption(CardsquareFilterIds.TYPE_MODIFY, R.string.card_type_modify),
    PoolFilterOption(CardsquareFilterIds.TYPE_EVENT, R.string.card_type_event),
    PoolFilterOption(CardsquareFilterIds.TYPE_ASSIST, R.string.card_type_assist),
)

/** 标签筛选项：官方 `action_tag`（1..10；10 秘传、9 其他标签在末尾） */
internal val TAG_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, R.string.deckbuilder_filter_all),
    PoolFilterOption(CardsquareFilterIds.TAG_WEAPON, R.string.deckbuilder_tag_weapon),
    PoolFilterOption(CardsquareFilterIds.TAG_ARTIFACT, R.string.deckbuilder_tag_artifact),
    PoolFilterOption(CardsquareFilterIds.TAG_TALENT, R.string.deckbuilder_tag_talent),
    PoolFilterOption(CardsquareFilterIds.TAG_FOOD, R.string.deckbuilder_tag_food),
    PoolFilterOption(CardsquareFilterIds.TAG_ITEM, R.string.deckbuilder_tag_item),
    PoolFilterOption(CardsquareFilterIds.TAG_PARTNER, R.string.deckbuilder_tag_companion),
    PoolFilterOption(CardsquareFilterIds.TAG_PLACE, R.string.deckbuilder_tag_location),
    PoolFilterOption(CardsquareFilterIds.TAG_RESONANCE, R.string.deckbuilder_tag_resonance),
    PoolFilterOption(CardsquareFilterIds.TAG_LEGEND, R.string.deckbuilder_tag_legend),
    PoolFilterOption(CardsquareFilterIds.TAG_OTHER, R.string.deckbuilder_tag_other),
)

/** 花费筛选项的 id：1..7 = 花费 0..6，8 = 其他花费（文案按 id 现算，不放进 [PoolFilterOption]） */
internal val COST_FILTER_IDS: List<Int?> =
    listOf(null) + (CardsquareFilterIds.COST_ZERO..(CardsquareFilterIds.COST_ZERO + 6)).toList() + CardsquareFilterIds.COST_OTHER

/** 花费筛选 id → 文案：null 不限；1..7 → 花费 (id−1)；8 → 其他花费 */
@Composable
internal fun costFilterLabel(id: Int?): String = when {
    id == null -> stringResource(R.string.deckbuilder_filter_all)
    id == CardsquareFilterIds.COST_OTHER -> stringResource(R.string.deckbuilder_cost_other)
    else -> stringResource(R.string.deckbuilder_cost_value, id - 1)
}

/**
 * 卡池。数据为空且请求失败时给整块错误态；有旧数据时挂一行「加载失败 + 重试」横幅（不影响继续用旧池子）；
 * 目录来自过期缓存时再挂一行 [R.string.deckbuilder_pool_stale]。
 * 长按看详情只对行动牌可用（官方 `wiki_url` 给 content id）；角色牌没有详情入口（V58 不做名称索引兜底）。
 */
@Composable
internal fun DeckPool(
    state: DeckBuilderUiState,
    onSelectTab: (PoolTab) -> Unit,
    onElementFilter: (Int?) -> Unit,
    onTypeFilter: (Int?) -> Unit,
    onTagFilter: (Int?) -> Unit,
    onCostFilter: (Int?) -> Unit,
    onToggleRole: (Int) -> Unit,
    onToggleAction: (DeckCard) -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val roles = remember(state.rolePool, state.elementFilter) {
        filterRolePool(state.rolePool, state.elementFilter)
    }
    val actions = remember(state.actionPool, state.typeFilter, state.tagFilter, state.costFilter) {
        filterActionPool(state.actionPool, state.typeFilter, state.tagFilter, state.costFilter)
    }
    val showingRoles = state.poolTab == PoolTab.Roles
    val current = if (showingRoles) roles else actions
    // 整块错误态只看未筛选的原始池：筛选后为空是另一回事（「没有符合条件的牌」）
    val unfilteredEmpty = if (showingRoles) state.rolePool.isEmpty() else state.actionPool.isEmpty()

    Column(modifier = modifier) {
        TabRow(selectedTabIndex = if (showingRoles) 0 else 1) {
            Tab(
                selected = showingRoles,
                onClick = { onSelectTab(PoolTab.Roles) },
                text = {
                    Text(stringResource(R.string.deckbuilder_role_count, state.draft.roleIds.size, DECK_ROLE_LIMIT))
                },
            )
            Tab(
                selected = !showingRoles,
                onClick = { onSelectTab(PoolTab.Actions) },
                text = {
                    Text(stringResource(R.string.deckbuilder_action_count, state.draft.actionIds.size, DECK_ACTION_LIMIT))
                },
            )
        }
        if (state.poolLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showingRoles) {
                FilterDropdown(
                    title = stringResource(R.string.deckbuilder_filter_element),
                    selected = state.elementFilter,
                    options = ELEMENT_FILTER_OPTIONS,
                    onPick = onElementFilter,
                )
            } else {
                FilterDropdown(
                    title = stringResource(R.string.deckbuilder_filter_type),
                    selected = state.typeFilter,
                    options = TYPE_FILTER_OPTIONS,
                    onPick = onTypeFilter,
                )
                FilterDropdown(
                    title = stringResource(R.string.deckbuilder_filter_tag),
                    selected = state.tagFilter,
                    options = TAG_FILTER_OPTIONS,
                    onPick = onTagFilter,
                )
                FilterDropdown(
                    title = stringResource(R.string.deckbuilder_filter_cost),
                    selected = state.costFilter,
                    ids = COST_FILTER_IDS,
                    label = { id -> costFilterLabel(id) },
                    onPick = onCostFilter,
                )
            }
        }
        if (state.poolStale) {
            Text(
                text = stringResource(R.string.deckbuilder_pool_stale),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        // 有旧池子时刷新失败：挂一条可重试的横幅（否则玩家会以为眼前是「新角色的池子」）
        if (state.poolFailed && !unfilteredEmpty) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.deckbuilder_pool_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.action_retry), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        // 整块错误态只看**未筛选**的原始池：筛选后为空是另一回事（「没有符合条件的牌」）
        when {            state.poolFailed && unfilteredEmpty -> PoolErrorState(onRetry = onRetry, modifier = Modifier.weight(1f))
            current.isEmpty() && !state.poolLoading -> {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.deckbuilder_pool_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val rolesFull = state.draft.roleIds.size >= DECK_ROLE_LIMIT
                val actionsFull = state.draft.actionIds.size >= DECK_ACTION_LIMIT
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (showingRoles) ROLE_POOL_COLUMNS else ACTION_POOL_COLUMNS),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(current, key = { index, card -> stableItemKey(card.id, index) }) { _, card ->
                        if (showingRoles) {
                            val selected = card.id in state.draft.roleIds
                            PoolCard(
                                card = card,
                                count = null,
                                selected = selected,
                                dimmed = rolesFull && !selected,
                                onClick = { onToggleRole(card.id) },
                            )
                        } else {
                            val count = actionCount(state.draft, card.id)
                            PoolCard(
                                card = card,
                                count = count,
                                selected = count > 0,
                                // 满 30 张时只有「已选中的牌」还能点（点掉一张 / 清空一叠），未选中的变淡但仍可点（给提示）
                                dimmed = actionsFull && count == 0,
                                onClick = { onToggleAction(card) },
                                onLongClick = card.wikiContentId?.let { { onOpenCard(card) } },
                            )
                        }
                    }
                }
                // 满员提示放在网格底部一行极短说明之外不再加：点击时由 Snackbar 给明确文案
                if (!showingRoles && actionsFull) {
                    // 让「满 30」这件事在界面上也可见，而不是只在点击时才提示
                    Text(
                        text = stringResource(R.string.deckbuilder_action_limit_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** 筛选按钮 + 下拉：按钮文字 = 「维度 · 当前值」 */
@Composable
private fun FilterDropdown(
    title: String,
    selected: Int?,
    options: List<PoolFilterOption>,
    onPick: (Int?) -> Unit,
) {
    val selectedLabel = stringResource(options.firstOrNull { it.id == selected }?.labelRes ?: R.string.deckbuilder_filter_all)
    FilterDropdownShell(title = title, selectedLabel = selectedLabel) { dismiss ->
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(stringResource(option.labelRes)) },
                onClick = {
                    onPick(option.id)
                    dismiss()
                },
            )
        }
    }
}

/** 花费下拉：选项文案带数字，不能走 [PoolFilterOption] 的 @StringRes */
@Composable
private fun FilterDropdown(
    title: String,
    selected: Int?,
    ids: List<Int?>,
    label: @Composable (Int?) -> String,
    onPick: (Int?) -> Unit,
) {
    FilterDropdownShell(title = title, selectedLabel = label(selected)) { dismiss ->
        ids.forEach { id ->
            DropdownMenuItem(
                text = { Text(label(id)) },
                onClick = {
                    onPick(id)
                    dismiss()
                },
            )
        }
    }
}

@Composable
private fun FilterDropdownShell(
    title: String,
    selectedLabel: String,
    items: @Composable (dismiss: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(text = "$title · $selectedLabel", style = MaterialTheme.typography.labelLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items { open = false }
        }
    }
}

/**
 * 一格卡池卡面：选中描边 + 张数角标；[dimmed] 只是视觉变淡（仍可点，由 ViewModel 给提示）。
 * 长按回调只在给了 [onLongClick] 时挂上（行动牌才有详情入口）。
 */
@Composable
private fun PoolCard(
    card: DeckCard,
    count: Int?,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Box(modifier = Modifier.alpha(if (dimmed) 0.45f else 1f)) {
        DeckCardFace(
            card = card,
            modifier = Modifier
                .fillMaxWidth()
                .cardFaceAspectRatio(),
            count = count,
            onClick = onClick,
            onLongClick = onLongClick,
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.dp, MaterialTheme.colorScheme.primary, DeckCardShape),
            )
        }
    }
}

/** 池子为空且请求失败：整块错误态 + 重试 */
@Composable
private fun PoolErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.deckbuilder_pool_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}
