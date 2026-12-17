// 组牌器卡池（V61）：分段 Tab + 搜索框 + 筛选 / 排序图标 + 分区卡面网格。
// 排序只有「默认 / 首字母」两档；默认排序在网格里插全宽分区标题（角色按元素，行动牌按天赋/装备/支援/事件）。
// 筛选只通过图标 tint 表示是否生效，不再显示数字 badge；满编后点未选牌静默 no-op，不占卡池高度。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_retry
import com.gigi.tcg.shared.generated.card_type_action
import com.gigi.tcg.shared.generated.card_type_assist
import com.gigi.tcg.shared.generated.card_type_character
import com.gigi.tcg.shared.generated.card_type_event
import com.gigi.tcg.shared.generated.card_type_modify
import com.gigi.tcg.shared.generated.deckbuilder_camp_abyss
import com.gigi.tcg.shared.generated.deckbuilder_camp_eremites
import com.gigi.tcg.shared.generated.deckbuilder_camp_fatui
import com.gigi.tcg.shared.generated.deckbuilder_camp_fontaine
import com.gigi.tcg.shared.generated.deckbuilder_camp_inazuma
import com.gigi.tcg.shared.generated.deckbuilder_camp_liyue
import com.gigi.tcg.shared.generated.deckbuilder_camp_mondstadt
import com.gigi.tcg.shared.generated.deckbuilder_camp_monster
import com.gigi.tcg.shared.generated.deckbuilder_camp_natlan
import com.gigi.tcg.shared.generated.deckbuilder_camp_nodkrai
import com.gigi.tcg.shared.generated.deckbuilder_camp_sacred_beast
import com.gigi.tcg.shared.generated.deckbuilder_camp_snezhnaya
import com.gigi.tcg.shared.generated.deckbuilder_camp_sumeru
import com.gigi.tcg.shared.generated.deckbuilder_cost_value
import com.gigi.tcg.shared.generated.deckbuilder_element_electric
import com.gigi.tcg.shared.generated.deckbuilder_element_fire
import com.gigi.tcg.shared.generated.deckbuilder_element_grass
import com.gigi.tcg.shared.generated.deckbuilder_element_ice
import com.gigi.tcg.shared.generated.deckbuilder_element_other
import com.gigi.tcg.shared.generated.deckbuilder_element_rock
import com.gigi.tcg.shared.generated.deckbuilder_element_water
import com.gigi.tcg.shared.generated.deckbuilder_element_wind
import com.gigi.tcg.shared.generated.deckbuilder_filter
import com.gigi.tcg.shared.generated.deckbuilder_filter_all
import com.gigi.tcg.shared.generated.deckbuilder_filter_reset
import com.gigi.tcg.shared.generated.deckbuilder_pool_empty
import com.gigi.tcg.shared.generated.deckbuilder_pool_failed
import com.gigi.tcg.shared.generated.deckbuilder_pool_stale
import com.gigi.tcg.shared.generated.deckbuilder_refresh
import com.gigi.tcg.shared.generated.deckbuilder_search_hint
import com.gigi.tcg.shared.generated.deckbuilder_section_other
import com.gigi.tcg.shared.generated.deckbuilder_section_talent
import com.gigi.tcg.shared.generated.deckbuilder_sort
import com.gigi.tcg.shared.generated.deckbuilder_sort_default
import com.gigi.tcg.shared.generated.deckbuilder_sort_initial
import com.gigi.tcg.shared.generated.deckbuilder_tag_artifact
import com.gigi.tcg.shared.generated.deckbuilder_tag_companion
import com.gigi.tcg.shared.generated.deckbuilder_tag_food
import com.gigi.tcg.shared.generated.deckbuilder_tag_item
import com.gigi.tcg.shared.generated.deckbuilder_tag_legend
import com.gigi.tcg.shared.generated.deckbuilder_tag_location
import com.gigi.tcg.shared.generated.deckbuilder_tag_other
import com.gigi.tcg.shared.generated.deckbuilder_tag_resonance
import com.gigi.tcg.shared.generated.deckbuilder_tag_talent
import com.gigi.tcg.shared.generated.deckbuilder_tag_weapon
import com.gigi.tcg.shared.generated.deckbuilder_unknown_card
import com.gigi.tcg.shared.generated.deckbuilder_weapon_bow
import com.gigi.tcg.shared.generated.deckbuilder_weapon_catalyst
import com.gigi.tcg.shared.generated.deckbuilder_weapon_claymore
import com.gigi.tcg.shared.generated.deckbuilder_weapon_other
import com.gigi.tcg.shared.generated.deckbuilder_weapon_polearm
import com.gigi.tcg.shared.generated.deckbuilder_weapon_sword
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import com.gigi.tcg.domain.deck.CardsquareFilterIds
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.actionCount
import com.gigi.tcg.ui.components.CompactSearchField
import com.gigi.tcg.ui.components.ContextMenuItem
import com.gigi.tcg.ui.components.DeckCardShape
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.shared.generated.deck_context_add_card
import com.gigi.tcg.shared.generated.deck_context_add_one
import com.gigi.tcg.shared.generated.deck_context_remove_one
import com.gigi.tcg.shared.generated.deck_context_remove_role
import com.gigi.tcg.shared.generated.deck_context_view_detail

/**
 * P2-6 自适应口径：手机列数是「下限」，桌面宽窗才往上加。
 * 反推自 360dp 屏：内容宽 336dp（左右各 12dp）、间距 6dp
 *   角色 5 列 ⇒ 最小格宽 62dp（(336+6)/(62+6)=5.03）
 *   行动 6 列 ⇒ 最小格宽 50dp（(336+6)/(50+6)=6.1）
 */
private const val ROLE_POOL_MIN_ITEM_WIDTH_DP = 62f
private const val ACTION_POOL_MIN_ITEM_WIDTH_DP = 50f

/**
 * 卡池专属卡宽上限（dp）：**不能用 [DESKTOP_CARD_MAX_WIDTH_DP]=160**。
 *
 * 2026-12-16 用户图1：全屏（1463dp 宽，卡池可用约 1035dp）以前落进桌面档，按 160dp 上限只排 7 列、
 * 单格 ~150dp，卡面被放大到原生位图的 ~2.2 倍，肉眼就是「糊掉」；而正常窗口（约 1086dp 宽，
 * 卡池约 740dp）落在手机档，12 列 × ~66dp 反而清晰。同机同 DPI 下两种档位差 2.2 倍 = 拉伸。
 *
 * 所以卡池按**卡面原生位图 1:1 附近**定上限（正常窗口实测 66dp / 行动牌 55dp 左右），
 * 到上限后**只增列**（[POOL_MAX_COLUMNS]=16），全屏与窗口的卡面尺寸因此一致，不再靠放大填充空宽。
 */
internal const val ROLE_POOL_MAX_ITEM_WIDTH_DP = 68f
internal const val ACTION_POOL_MAX_ITEM_WIDTH_DP = 54f

/**
 * 卡池列数上限：16。全屏卡池 1035dp 时角色 15 列（单格 ~63dp）、行动 16 列（单格 ~59dp），
 * 与正常窗口的 66dp / 50dp 基本齐平；再宽（>1463dp）也只会被卡宽上限夹住、由
 * `widthIn(max = gridMaxDp)` 居中留白，不会重新放大。
 *
 * 两个上限的取值还顺手抹平了 840dp 断点：840dp 前是手机档（角色 12 列 × 65.5dp、行动 15 列 × 50dp），
 * 刚过断点是 12 列 × 66.5dp / 15 列 × 50.4dp —— 卡面尺寸连续，不会在断点处突然变大变小。
 */
internal const val POOL_MAX_COLUMNS = 16
private val POOL_CONTENT_PADDING = 12.dp
private val POOL_ITEM_SPACING = 6.dp

/** 数字筛选 chip：[id] 为 null = 不限 */
internal data class PoolFilterOption(val id: Int?, val labelRes: StringResource)

/** 文本筛选 chip（角色武器 / 阵营）：值是图鉴 ext 里的原始中文值 */
internal data class TextFilterOption(val value: String, val labelRes: StringResource)

/**
 * 元素筛选项：官方 `role_element` 的 id（**301 冰 / 302 水 / 303 火 / 304 雷 / 305 岩 / 306 草 / 307 风**，
 * 2026-12-05 从 `common_conf` 实测；不要按元素习惯顺序猜）。
 */
internal val ELEMENT_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, Res.string.deckbuilder_filter_all),
    PoolFilterOption(301, Res.string.deckbuilder_element_ice),
    PoolFilterOption(302, Res.string.deckbuilder_element_water),
    PoolFilterOption(303, Res.string.deckbuilder_element_fire),
    PoolFilterOption(304, Res.string.deckbuilder_element_electric),
    PoolFilterOption(305, Res.string.deckbuilder_element_rock),
    PoolFilterOption(306, Res.string.deckbuilder_element_grass),
    PoolFilterOption(307, Res.string.deckbuilder_element_wind),
)

/** 武器筛选值：图鉴 ext 的「武器/…」原值；顺序按角色接口实测的 6 类 */
internal val WEAPON_FILTER_OPTIONS: List<TextFilterOption> = listOf(
    TextFilterOption("单手剑", Res.string.deckbuilder_weapon_sword),
    TextFilterOption("法器", Res.string.deckbuilder_weapon_catalyst),
    TextFilterOption("弓", Res.string.deckbuilder_weapon_bow),
    TextFilterOption("其他武器", Res.string.deckbuilder_weapon_other),
    TextFilterOption("双手剑", Res.string.deckbuilder_weapon_claymore),
    TextFilterOption("长柄武器", Res.string.deckbuilder_weapon_polearm),
)

/**
 * 阵营筛选值：图鉴 ext 的「阵营/…」原值。
 * 顺序 = 米游社 Wiki 频道 233 `ch_ext.filter` 的「阵营」children 顺序（2026-12-07 核对）；
 * 「至冬」保留为官方预留项，当前无角色时由 available 自动隐藏。
 */
internal val CAMP_FILTER_OPTIONS: List<TextFilterOption> = listOf(
    TextFilterOption("蒙德", Res.string.deckbuilder_camp_mondstadt),
    TextFilterOption("璃月", Res.string.deckbuilder_camp_liyue),
    TextFilterOption("稻妻", Res.string.deckbuilder_camp_inazuma),
    TextFilterOption("须弥", Res.string.deckbuilder_camp_sumeru),
    TextFilterOption("枫丹", Res.string.deckbuilder_camp_fontaine),
    TextFilterOption("纳塔", Res.string.deckbuilder_camp_natlan),
    TextFilterOption("挪德卡莱", Res.string.deckbuilder_camp_nodkrai),
    TextFilterOption("至冬", Res.string.deckbuilder_camp_snezhnaya),
    TextFilterOption("愚人众", Res.string.deckbuilder_camp_fatui),
    TextFilterOption("镀金旅团", Res.string.deckbuilder_camp_eremites),
    TextFilterOption("魔物", Res.string.deckbuilder_camp_monster),
    TextFilterOption("圣骸兽", Res.string.deckbuilder_camp_sacred_beast),
    TextFilterOption("寰宇劫灭", Res.string.deckbuilder_camp_abyss),
)

/** 类型筛选项：官方 `action_type`（2 装备 / 5 事件 / 6 支援） */
internal val TYPE_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, Res.string.deckbuilder_filter_all),
    PoolFilterOption(CardsquareFilterIds.TYPE_MODIFY, Res.string.card_type_modify),
    PoolFilterOption(CardsquareFilterIds.TYPE_EVENT, Res.string.card_type_event),
    PoolFilterOption(CardsquareFilterIds.TYPE_ASSIST, Res.string.card_type_assist),
)

/** 标签筛选项：官方 `action_tag`（1..10；10 秘传、9 其他标签在末尾） */
internal val TAG_FILTER_OPTIONS: List<PoolFilterOption> = listOf(
    PoolFilterOption(null, Res.string.deckbuilder_filter_all),
    PoolFilterOption(CardsquareFilterIds.TAG_WEAPON, Res.string.deckbuilder_tag_weapon),
    PoolFilterOption(CardsquareFilterIds.TAG_ARTIFACT, Res.string.deckbuilder_tag_artifact),
    PoolFilterOption(CardsquareFilterIds.TAG_TALENT, Res.string.deckbuilder_tag_talent),
    PoolFilterOption(CardsquareFilterIds.TAG_FOOD, Res.string.deckbuilder_tag_food),
    PoolFilterOption(CardsquareFilterIds.TAG_ITEM, Res.string.deckbuilder_tag_item),
    PoolFilterOption(CardsquareFilterIds.TAG_PARTNER, Res.string.deckbuilder_tag_companion),
    PoolFilterOption(CardsquareFilterIds.TAG_PLACE, Res.string.deckbuilder_tag_location),
    PoolFilterOption(CardsquareFilterIds.TAG_RESONANCE, Res.string.deckbuilder_tag_resonance),
    PoolFilterOption(CardsquareFilterIds.TAG_LEGEND, Res.string.deckbuilder_tag_legend),
    PoolFilterOption(CardsquareFilterIds.TAG_OTHER, Res.string.deckbuilder_tag_other),
)

/** 花费筛选项的 id：1..7 = 花费 0..6（「其他花费」实测恒空，不提供） */
internal val COST_FILTER_IDS: List<Int?> =
    listOf(null) + (CardsquareFilterIds.COST_ZERO..(CardsquareFilterIds.COST_ZERO + 6)).toList()

/** 花费筛选 id → 文案：null 不限；1..7 → 花费 (id−1) */
@Composable
internal fun costFilterLabel(id: Int?): String = when {
    id == null -> stringResource(Res.string.deckbuilder_filter_all)
    else -> stringResource(Res.string.deckbuilder_cost_value, id - 1)
}

@Composable
private fun elementLabel(element: Int?): String = when (element) {
    null -> stringResource(Res.string.deckbuilder_element_other)
    else -> ELEMENT_FILTER_OPTIONS.firstOrNull { it.id == element }?.let { stringResource(it.labelRes) }
        ?: stringResource(Res.string.deckbuilder_element_other)
}

@Composable
private fun actionSectionLabel(section: ActionSection): String = when (section) {
    ActionSection.Talent -> stringResource(Res.string.deckbuilder_section_talent)
    ActionSection.Equipment -> stringResource(Res.string.card_type_modify)
    ActionSection.Support -> stringResource(Res.string.card_type_assist)
    ActionSection.Event -> stringResource(Res.string.card_type_event)
    ActionSection.Other -> stringResource(Res.string.deckbuilder_section_other)
}

/**
 * 卡池顶部分段 Tab：放在 BottomSheetScaffold 外，让展开态只覆盖 Tab 以下，
 * 避免 Scaffold 再扣一次 48dp 手柄后把 Tab 也算进 sheet 容器。
 */
@Composable
internal fun DeckPoolTabRow(selectedTab: PoolTab, onSelectTab: (PoolTab) -> Unit) {
    TabRow(selectedTabIndex = if (selectedTab == PoolTab.Roles) 0 else 1) {
        Tab(
            selected = selectedTab == PoolTab.Roles,
            onClick = { onSelectTab(PoolTab.Roles) },
            text = { Text(stringResource(Res.string.card_type_character)) },
        )
        Tab(
            selected = selectedTab == PoolTab.Actions,
            onClick = { onSelectTab(PoolTab.Actions) },
            text = { Text(stringResource(Res.string.card_type_action)) },
        )
    }
}

/**
 * 排序切换的「换页」过渡：排序是整块内容换人 —— 默认 ↔ 首字母时几乎每张卡都换格子，
 * 顶部一屏更是整排换成另一批牌。逐卡位移会是「几十张同时飞」，单层淡出再淡入又会在
 * 换内容那一帧露出空白（新内容的组合与图片解码发生在这帧，屏幕会白一下，看着像卡住）。
 *
 * 这里用两层：旧内容原样留在上层淡出，新内容在它下面**先组合好**（这一帧屏幕上仍是完整旧列表），
 * 旧内容淡到 0 之后新内容再淡入。全程没有空白帧，也没有两层同时半透明造成的重影。
 * 换页期间新旧两层都关掉逐卡动画（bulk），避免「整块淡入 + 每张卡再淡入」叠成两层。
 * 只有排序走这条路；搜索、筛选、仅显示已选仍用逐卡位移（那里本来就该看清谁挪到了哪里）。
 */
private class PoolTransition(
    /** 网格当前实际使用的排序：新内容一上来就是 [target]，可见性交给 inAlpha */
    val applied: DeckSort,
    /** 正在淡出的旧内容快照；null = 没有换页 */
    val outgoing: List<PoolEntry>?,
    val outStartIndex: Int,
    val outStartOffset: Int,
    val outAlpha: State<Float>,
    val inAlpha: State<Float>,
) {
    /** 换页中：逐卡动画全关 */
    val bulk: Boolean get() = outgoing != null
}

@Composable
private fun rememberPoolTransition(
    target: DeckSort,
    gridState: LazyGridState,
    /** 按指定排序产出条目：换页开始时用它把「旧排序的整屏内容」原样取出来做淡出层 */
    entriesFor: (DeckSort) -> List<PoolEntry>,
): PoolTransition {
    var applied by remember { mutableStateOf(target) }
    var outgoing by remember { mutableStateOf<List<PoolEntry>?>(null) }
    var startIndex by remember { mutableIntStateOf(0) }
    var startOffset by remember { mutableIntStateOf(0) }
    val outAlpha = remember { Animatable(1f) }
    val inAlpha = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (applied == target) return@LaunchedEffect
        // 先等排序菜单收起：新内容的组合、首帧布局要一次吃掉一百多毫秒（debug 包），
        // 和菜单退场动画撞在一起会看成「菜单卡住」。这一段屏幕本来就是静止的，等它更划算。
        delay(POOL_PAGE_SWAP_DELAY_MS)
        startIndex = gridState.firstVisibleItemIndex
        startOffset = gridState.firstVisibleItemScrollOffset
        outgoing = entriesFor(applied)
        applied = target
        outAlpha.snapTo(1f)
        inAlpha.snapTo(0f)
        outAlpha.animateTo(0f, tween(durationMillis = POOL_PAGE_OUT_MS, easing = LinearOutSlowInEasing))
        inAlpha.animateTo(1f, tween(durationMillis = POOL_PAGE_IN_MS, easing = FastOutSlowInEasing))
        // 淡入结束才拆旧层：提前拆会在两层的 0 之间闪一帧空白
        outgoing = null
    }
    return PoolTransition(applied, outgoing, startIndex, startOffset, outAlpha.asState(), inAlpha.asState())
}

/**
 * 卡池。数据为空且请求失败时给整块错误态；有旧数据时挂一行「加载失败 + 重试」横幅（不影响继续用旧池子）；
 * 目录来自过期缓存时再挂一行 [Res.string.deckbuilder_pool_stale]（右侧带刷新）。
 */

@Composable
internal fun DeckPool(
    state: DeckBuilderUiState,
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
    onSetRoleOnlySelected: (Boolean) -> Unit,
    onSetActionOnlySelected: (Boolean) -> Unit,
    onClearCurrentFilters: (PoolTab) -> Unit,
    onRoleQueryChange: (String) -> Unit,
    onActionQueryChange: (String) -> Unit,
    onRoleSortChange: (DeckSort) -> Unit,
    onActionSortChange: (DeckSort) -> Unit,
    onResetFilters: () -> Unit,
    onCycleRole: (Int) -> Unit,
    onCycleAction: (DeckCard) -> Unit,
    /** 右键菜单「减一张」：与抽屉的 −1 同一 VM 入口（`removeOneActionCard`），不复用循环回调 */
    onRemoveOneAction: (Int) -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
) {
    val roleBase = remember(
        state.rolePool,
        state.elementFilters,
        state.weaponFilters,
        state.campFilters,
        state.roleQuery,
        state.roleWikiMeta,
    ) {
        val base = filterRolePoolMulti(
            state.rolePool,
            state.elementFilters,
            state.weaponFilters,
            state.campFilters,
            state.roleWikiMeta,
        )
        searchRolePool(base, state.roleQuery)
    }
    val roles = remember(roleBase, state.roleOnlySelected, state.draft.roleIds) {
        if (state.roleOnlySelected) roleBase.filter { it.id in state.draft.roleIds } else roleBase
    }
    val actionBase = remember(
        state.actionPool,
        state.typeFilters,
        state.tagFilters,
        state.costFilters,
        state.actionQuery,
    ) {
        val base = filterActionPoolMulti(state.actionPool, state.typeFilters, state.tagFilters, state.costFilters)
        searchActionPool(base, state.actionQuery)
    }
    val actions = remember(actionBase, state.actionOnlySelected, state.draft.actionIds) {
        if (state.actionOnlySelected) actionBase.filter { it.id in state.draft.actionIds } else actionBase
    }
    val roleGridState = rememberLazyGridState()
    val actionGridState = rememberLazyGridState()
    val roleFx = rememberPoolTransition(
        target = state.roleSort,
        gridState = roleGridState,
        entriesFor = { sort ->
            val groups = rolePoolGroups(roles, sort, state.roleWikiRank)
            roleEntries(groups, duplicatedCardIds(groups.flatMap { it.cards }))
        },
    )
    val actionFx = rememberPoolTransition(
        target = state.actionSort,
        gridState = actionGridState,
        entriesFor = { sort ->
            val groups = actionPoolGroups(actions, sort, state.actionWikiRank)
            actionEntries(groups, duplicatedCardIds(groups.flatMap { it.cards }))
        },
    )
    val roleGroups = remember(roles, roleFx.applied, state.roleWikiRank) {
        rolePoolGroups(roles, roleFx.applied, state.roleWikiRank)
    }
    val rolePoolEntries = remember(roleGroups) {
        roleEntries(roleGroups, duplicatedCardIds(roleGroups.flatMap { it.cards }))
    }
    val actionGroups = remember(actions, actionFx.applied, state.actionWikiRank) {
        actionPoolGroups(actions, actionFx.applied, state.actionWikiRank)
    }
    val actionPoolEntries = remember(actionGroups) {
        actionEntries(actionGroups, duplicatedCardIds(actionGroups.flatMap { it.cards }))
    }
    val showingRoles = state.poolTab == PoolTab.Roles
    val currentCount = if (showingRoles) roles.size else actions.size
    val query = if (showingRoles) state.roleQuery else state.actionQuery
    val hasActiveFilter = if (showingRoles) state.hasRoleFilter else state.hasActionFilter
    // 只在「筛选后为空」的空态里用来给一个「清除筛选」出口，不用于任何数量展示
    val hasActiveQueryOrFilter = hasActiveFilter || query.isNotBlank()
    val activeSort = if (showingRoles) state.roleSort else state.actionSort
    var filterOpen by remember { mutableStateOf(false) }
    // 整块错误态只看未筛选的原始池：筛选后为空是另一回事（「没有符合条件的牌」）
    val unfilteredEmpty = if (showingRoles) state.rolePool.isEmpty() else state.actionPool.isEmpty()

    // 列表换了成员或顺序就回到顶部：requestScrollToItem 是非挂起版本，
    // 在数据变化这一帧就生效，不会先按旧滚动位置布一次局、再跳一下（那一下看着就像「闪了一下」）
    LaunchedEffect(
        state.elementFilters,
        state.weaponFilters,
        state.campFilters,
        state.roleQuery,
        state.roleOnlySelected,
        roleFx.applied,
        state.roleWikiRank,
    ) {
        roleGridState.requestScrollToItem(0)
    }
    LaunchedEffect(
        state.typeFilters,
        state.tagFilters,
        state.costFilters,
        state.actionOnlySelected,
        state.actionQuery,
        actionFx.applied,
        state.actionWikiRank,
    ) {
        actionGridState.requestScrollToItem(0)
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CompactSearchField(
                value = query,
                onValueChange = if (showingRoles) onRoleQueryChange else onActionQueryChange,
                placeholder = stringResource(Res.string.deckbuilder_search_hint),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { filterOpen = true }) {
                Icon(
                    imageVector = Icons.Outlined.FilterAlt,
                    contentDescription = stringResource(Res.string.deckbuilder_filter),
                    tint = if (hasActiveFilter) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            SortMenuButton(
                selected = activeSort,
                onPick = if (showingRoles) onRoleSortChange else onActionSortChange,
            )
        }
        if (state.poolStale) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.deckbuilder_pool_stale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(Res.string.deckbuilder_refresh), style = MaterialTheme.typography.labelMedium)
                }
            }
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
                    text = stringResource(Res.string.deckbuilder_pool_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(Res.string.action_retry), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        // 满编后点未选牌：静默 no-op，不再占一行提示，避免把卡池往下推
        Box(modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            // LazyGrid 在桌面 CMP 下会把滚动出上界的卡片画到搜索栏上方；在容器层裁掉。
            .clipToBounds()) {
            when {
                state.poolFailed && unfilteredEmpty ->
                    PoolErrorState(onRetry = onRetry, modifier = Modifier.fillMaxSize())
                currentCount == 0 && !state.poolLoading && !state.imageImporting -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(Res.string.deckbuilder_pool_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (hasActiveQueryOrFilter) {
                            TextButton(onClick = onResetFilters) {
                                Text(stringResource(Res.string.deckbuilder_filter_reset))
                            }
                        }
                    }
                }
                else -> {
                    val rolesFull = state.draft.roleIds.size >= DECK_ROLE_LIMIT
                    val actionsFull = state.draft.actionIds.size >= DECK_ACTION_LIMIT
                    // C2：两个网格都保活，只切 alpha/zIndex。切 Tab 不再销毁/重建可见项，
                    // 代价是两个 LazyGrid 各自保留自己的滚动位置与已组合项。
                    Box(modifier = Modifier.fillMaxSize()) {
                        RolePoolGrid(
                            entries = rolePoolEntries,
                            draft = state.draft,
                            busy = state.busy,
                            resolving = state.resolving,
                            rolesFull = rolesFull,
                            wikiId = { card -> state.wikiId(card) },
                            onCycleRole = onCycleRole,
                            onOpenCard = onOpenCard,
                            state = roleGridState,
                            animateItems = !roleFx.bulk,
                            readOnly = readOnly,
                            modifier = Modifier
                                .fillMaxSize()
                                // 换页的透明度走 graphicsLayer：逐帧只重绘，不触发重组
                                .graphicsLayer { alpha = if (showingRoles) roleFx.inAlpha.value else 0f }
                                .zIndex(if (showingRoles) 1f else 0f)
                                .then(if (showingRoles) Modifier else Modifier.clearAndSetSemantics {}),
                        )
                        ActionPoolGrid(
                            entries = actionPoolEntries,
                            draft = state.draft,
                            busy = state.busy,
                            resolving = state.resolving,
                            actionsFull = actionsFull,
                            wikiId = { card -> state.wikiId(card) },
                            onCycleAction = onCycleAction,
                            onRemoveOneAction = onRemoveOneAction,
                            onOpenCard = onOpenCard,
                            state = actionGridState,
                            animateItems = !actionFx.bulk,
                            readOnly = readOnly,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (showingRoles) 0f else actionFx.inAlpha.value }
                                .zIndex(if (showingRoles) 0f else 1f)
                                .then(if (showingRoles) Modifier.clearAndSetSemantics {} else Modifier),
                        )
                        // 旧排序的整屏内容留在上层淡出：新内容在下面已经组合好，换内容那一帧不会露白
                        roleFx.outgoing?.let { outgoing ->
                            val frozen = remember(outgoing, roleFx.outStartIndex, roleFx.outStartOffset) {
                                LazyGridState(roleFx.outStartIndex, roleFx.outStartOffset)
                            }
                            RolePoolGrid(
                                entries = outgoing,
                                draft = state.draft,
                                // busy = 点在淡出层上也不动手牌
                                busy = true,
                                resolving = true,
                                rolesFull = rolesFull,
                                wikiId = { null },
                                onCycleRole = {},
                                onOpenCard = {},
                                state = frozen,
                                animateItems = false,
                                readOnly = readOnly,
                                userScrollEnabled = false,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = if (showingRoles) roleFx.outAlpha.value else 0f }
                                    .zIndex(if (showingRoles) 2f else 0f)
                                    // 淡出层只是给眼睛看的旧画面，不进无障碍树（否则同一屏会读两遍）
                                    .clearAndSetSemantics {},
                            )
                        }
                        actionFx.outgoing?.let { outgoing ->
                            val frozen = remember(outgoing, actionFx.outStartIndex, actionFx.outStartOffset) {
                                LazyGridState(actionFx.outStartIndex, actionFx.outStartOffset)
                            }
                            ActionPoolGrid(
                                entries = outgoing,
                                draft = state.draft,
                                busy = true,
                                resolving = true,
                                actionsFull = actionsFull,
                                wikiId = { null },
                                onCycleAction = {},
                                onRemoveOneAction = {},
                                onOpenCard = {},
                                state = frozen,
                                animateItems = false,
                                readOnly = readOnly,
                                userScrollEnabled = false,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = if (showingRoles) 0f else actionFx.outAlpha.value }
                                    .zIndex(if (showingRoles) 0f else 2f)
                                    .clearAndSetSemantics {},
                            )
                        }
                        }
                }
            }
        }
        if (filterOpen) {
            DeckFilterSheet(
                state = state,
                showingRoles = showingRoles,
                onToggleElement = onToggleElement,
                onClearElements = onClearElements,
                onToggleWeapon = onToggleWeapon,
                onClearWeapons = onClearWeapons,
                onToggleCamp = onToggleCamp,
                onClearCamps = onClearCamps,
                onToggleType = onToggleType,
                onClearTypes = onClearTypes,
                onToggleTag = onToggleTag,
                onClearTags = onClearTags,
                onToggleCost = onToggleCost,
                onClearCosts = onClearCosts,
                onOnlySelected = if (showingRoles) onSetRoleOnlySelected else onSetActionOnlySelected,
                onClearFilters = { onClearCurrentFilters(if (showingRoles) PoolTab.Roles else PoolTab.Actions) },
                onDismiss = { filterOpen = false },
            )
        }
    }
}

/**
 * 卡池网格的一行内容：分区标题或一张卡。
 * 两个网格都只用**一次 items 调用**（而不是按分区多次 items）：排序切换会改变分区数量，
 * 多次 items 会换掉 LazyGrid 的区间结构，整屏已组合的卡面被迫重建 —— 表现就是换序瞬间
 * 一整屏灰色占位、图片重新解码、动画期间掉帧。摊平成一条带 key 的列表后，结构不变，
 * 只有 key 重排，Compose 能复用原来的卡面与 Coil painter，换序就只剩下位移动画。
 */
private sealed interface PoolEntry {
    val key: String

    data class Header(
        override val key: String,
        val element: Int? = null,
        val section: ActionSection? = null,
    ) : PoolEntry

    data class Card(override val key: String, val card: DeckCard) : PoolEntry
}

private fun roleEntries(groups: List<RolePoolGroup>, duplicatedIds: Set<Int>): List<PoolEntry> =
    buildList {
        groups.forEach { group ->
            if (group.element != null) {
                add(PoolEntry.Header("role-section-${group.element}", element = group.element))
            }
            group.cards.forEachIndexed { index, card ->
                add(PoolEntry.Card(poolCardKey(card, index, duplicatedIds), card))
            }
        }
    }

private fun actionEntries(groups: List<ActionPoolGroup>, duplicatedIds: Set<Int>): List<PoolEntry> =
    buildList {
        groups.forEach { group ->
            if (group.section != null) {
                add(PoolEntry.Header("action-section-${group.section}", section = group.section))
            }
            group.cards.forEachIndexed { index, card ->
                add(PoolEntry.Card(poolCardKey(card, index, duplicatedIds), card))
            }
        }
    }

private fun duplicatedCardIds(cards: List<DeckCard>): Set<Int> =
    cards.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys

@Composable
private fun RolePoolGrid(
    entries: List<PoolEntry>,
    draft: DeckDraft,
    busy: Boolean,
    resolving: Boolean,
    rolesFull: Boolean,
    wikiId: (DeckCard) -> Long?,
    onCycleRole: (Int) -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    state: LazyGridState,
    /** false = 排序换页中，逐卡动画全关（此时整块在淡出/淡入，逐卡再动就是三层叠加） */
    animateItems: Boolean,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
) {
    // P2-6：桌面右键菜单文案。🔴 角色池的点击是「切换」语义（选中再点 = 移出），
    // 所以菜单文案必须跟着 selected 走，否则会出现「写着加入、点了其实移出」的错语义。
    val addLabel = stringResource(Res.string.deck_context_add_card)
    val removeRoleLabel = stringResource(Res.string.deck_context_remove_role)
    val detailLabel = stringResource(Res.string.deck_context_view_detail)
    BoxWithConstraints(modifier = modifier) {
        // 🔴 LazyVerticalGrid(Fixed(n)) 把 item 约束成 minWidth=maxWidth=格子宽，item 上的 width/widthIn
        // 会被夹回格子宽 ⇒ 上限靠缩容器落地：网格夹到 n·cell+(n-1)·gap+2·padding，格子天然 ≤ 卡池上限。
        val innerWidthDp = maxWidth.value - POOL_CONTENT_PADDING.value * 2
        val columns = cardColumns(
            availableWidthDp = innerWidthDp,
            minItemWidthDp = ROLE_POOL_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = ROLE_POOL_MAX_ITEM_WIDTH_DP,
            gapDp = POOL_ITEM_SPACING.value,
            maxColumns = POOL_MAX_COLUMNS,
        )
        val cellDp = cardItemWidthDp(
            availableWidthDp = innerWidthDp,
            columns = columns,
            minItemWidthDp = ROLE_POOL_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = ROLE_POOL_MAX_ITEM_WIDTH_DP,
            gapDp = POOL_ITEM_SPACING.value,
        )
        val gridMaxDp = columns * cellDp + (columns - 1) * POOL_ITEM_SPACING.value + POOL_CONTENT_PADDING.value * 2
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.widthIn(max = gridMaxDp.dp).fillMaxSize(),
                state = state,
                userScrollEnabled = userScrollEnabled,
                contentPadding = PaddingValues(horizontal = POOL_CONTENT_PADDING, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(POOL_ITEM_SPACING),
                verticalArrangement = Arrangement.spacedBy(POOL_ITEM_SPACING),
            ) {
            items(
                items = entries,
                key = { it.key },
                span = { entry -> if (entry is PoolEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { entry -> if (entry is PoolEntry.Header) "role-section" else "role" },
            ) { entry ->
                when (entry) {
                    is PoolEntry.Header -> PoolSectionHeader(
                        elementLabel(entry.element!!),
                        modifier = if (animateItems) poolHeaderMotion() else Modifier,
                    )
                    is PoolEntry.Card -> {
                        val card = entry.card
                        val selected = card.id in draft.roleIds
                        val openDetail = wikiId(card)?.let { { onOpenCard(card) } }
                        val menu = listOf(
                            ContextMenuItem(
                                // 选中 ⇒ 这一项此刻的语义是「移出角色」；未选中 ⇒ 「加入牌组」
                                label = if (selected) removeRoleLabel else addLabel,
                                enabled = !readOnly && !busy && !resolving,
                                onClick = { onCycleRole(card.id) },
                            ),
                            ContextMenuItem(
                                label = detailLabel,
                                enabled = openDetail != null,
                                onClick = { openDetail?.invoke() },
                            ),
                        )
                        PoolCard(
                            card = card,
                            selected = selected,
                            dimmed = if (readOnly) false else rolesFull && !selected,
                            enabled = !busy && !resolving,
                            onClick = if (readOnly) { { onOpenCard(card) } } else { { onCycleRole(card.id) } },
                            onLongClick = openDetail,
                            contextMenu = menu,
                            modifier = if (animateItems) poolCardMotion() else Modifier,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ActionPoolGrid(
    entries: List<PoolEntry>,
    draft: DeckDraft,
    busy: Boolean,
    resolving: Boolean,
    actionsFull: Boolean,
    wikiId: (DeckCard) -> Long?,
    onCycleAction: (DeckCard) -> Unit,
    onRemoveOneAction: (Int) -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    state: LazyGridState,
    /** false = 排序换页中，逐卡动画全关 */
    animateItems: Boolean,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
) {
    // P2-6：桌面右键菜单文案（行动牌池 = 加一张 / 减一张 / 查看详情）
    val addOneLabel = stringResource(Res.string.deck_context_add_one)
    val removeOneLabel = stringResource(Res.string.deck_context_remove_one)
    val detailLabel = stringResource(Res.string.deck_context_view_detail)
    BoxWithConstraints(modifier = modifier) {
        // 🔴 同角色池：缩容器落地卡池上限（LazyVerticalGrid 会把 item 约束成格子宽）。
        val innerWidthDp = maxWidth.value - POOL_CONTENT_PADDING.value * 2
        val columns = cardColumns(
            availableWidthDp = innerWidthDp,
            minItemWidthDp = ACTION_POOL_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = ACTION_POOL_MAX_ITEM_WIDTH_DP,
            gapDp = POOL_ITEM_SPACING.value,
            maxColumns = POOL_MAX_COLUMNS,
        )
        val cellDp = cardItemWidthDp(
            availableWidthDp = innerWidthDp,
            columns = columns,
            minItemWidthDp = ACTION_POOL_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = ACTION_POOL_MAX_ITEM_WIDTH_DP,
            gapDp = POOL_ITEM_SPACING.value,
        )
        val gridMaxDp = columns * cellDp + (columns - 1) * POOL_ITEM_SPACING.value + POOL_CONTENT_PADDING.value * 2
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.widthIn(max = gridMaxDp.dp).fillMaxSize(),
                state = state,
                userScrollEnabled = userScrollEnabled,
                contentPadding = PaddingValues(horizontal = POOL_CONTENT_PADDING, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(POOL_ITEM_SPACING),
                verticalArrangement = Arrangement.spacedBy(POOL_ITEM_SPACING),
            ) {
            items(
                items = entries,
                key = { it.key },
                span = { entry -> if (entry is PoolEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { entry -> if (entry is PoolEntry.Header) "action-section" else "action" },
            ) { entry ->
                when (entry) {
                    is PoolEntry.Header -> PoolSectionHeader(
                        actionSectionLabel(entry.section!!),
                        modifier = if (animateItems) poolHeaderMotion() else Modifier,
                    )
                    is PoolEntry.Card -> {
                        val card = entry.card
                        val count = actionCount(draft, card.id)
                        val openDetail = wikiId(card)?.let { { onOpenCard(card) } }
                        // 🔴 onCycleAction 是 0→1→2→0 循环：count=2 时再调就是清零，语义上不是「加一张」。
                        // 所以「加一张」只在 count < maxCount 且未满 30 时可用（此时循环的下一跳必然是 +1），
                        // 「减一张」走独立的 removeOneActionCard，绝不借循环回调。
                        val canAddOne = !readOnly && !busy && !resolving &&
                            count < card.maxCount && !actionsFull
                        val canRemoveOne = !readOnly && !busy && !resolving && count > 0
                        val menu = listOf(
                            ContextMenuItem(
                                label = addOneLabel,
                                enabled = canAddOne,
                                onClick = { onCycleAction(card) },
                            ),
                            ContextMenuItem(
                                label = removeOneLabel,
                                enabled = canRemoveOne,
                                onClick = { onRemoveOneAction(card.id) },
                            ),
                            ContextMenuItem(
                                label = detailLabel,
                                enabled = openDetail != null,
                                onClick = { openDetail?.invoke() },
                            ),
                        )
                        PoolCard(
                            card = card,
                            badgeText = if (count > 0) "${count}/${card.maxCount}" else null,
                            selected = count > 0,
                            dimmed = if (readOnly) false else actionsFull && count == 0,
                            enabled = !busy && !resolving,
                            onClick = if (readOnly) { { onOpenCard(card) } } else { { onCycleAction(card) } },
                            onLongClick = openDetail,
                            contextMenu = menu,
                            modifier = if (animateItems) poolCardMotion() else Modifier,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PoolSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 2.dp, top = 4.dp, bottom = 2.dp),
    )
}

/**
 * LazyGrid 的 key：默认只用卡 id，排序/筛选后同一张牌能被认出来并播放位移 + 淡入淡出；
 * 只有 id 真重复（兜底）时才拼下标，避免 key 冲突崩溃。
 */
private fun poolCardKey(card: DeckCard, index: Int, duplicatedIds: Set<Int>): String =
    if (card.id in duplicatedIds) "card-${card.id}-$index" else "card-${card.id}"

/** 排序图标 + 下拉：默认 / 首字母；图标 tint 恒定，当前排序只由菜单表达 */
@Composable
private fun SortMenuButton(selected: DeckSort, onPick: (DeckSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selectedBg = MaterialTheme.colorScheme.surfaceContainerHighest
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Outlined.SwapVert,
                contentDescription = stringResource(Res.string.deckbuilder_sort),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DeckSort.entries.forEach { sort ->
                DropdownMenuItem(
                    // 选中态只用底色表达；不加勾选图标，避免菜单左侧出现「跳动的一列」
                    modifier = if (sort == selected) Modifier.background(selectedBg) else Modifier,
                    text = { Text(sortLabel(sort)) },
                    onClick = {
                        onPick(sort)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun sortLabel(sort: DeckSort): String = when (sort) {
    DeckSort.Default -> stringResource(Res.string.deckbuilder_sort_default)
    DeckSort.Initial -> stringResource(Res.string.deckbuilder_sort_initial)
}

/**
 * 一格卡池卡面：卡图 + 牌名 + 张数角标（`n/max`）；[dimmed] 只是视觉变淡（仍可点，由 ViewModel 给提示）。
 * 长按回调只在给了 [onLongClick] 时挂上（行动牌才有详情入口）。
 * 卡面动画不在这里做开关：统一走 DeckCardFace → AppImage 的默认 shimmer + crossfade，与卡牌图鉴一致。
 */
@Composable
private fun PoolCard(
    card: DeckCard,
    selected: Boolean,
    dimmed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    onLongClick: (() -> Unit)? = null,
    contextMenu: List<ContextMenuItem> = emptyList(),
) {
    val desktop = LocalPlatform.current.isDesktop
    Column(modifier = modifier.alpha(if (dimmed) 0.45f else 1f)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // 内层 Box 按卡面尺寸包裹：选中描边 matchParentSize 贴着卡面，不跟着外层格子撑满
            Box {
                DeckCardFace(
                    card = card.copy(thumbUrl = card.poolThumbUrl ?: card.thumbUrl),
                    modifier = Modifier
                        .then(if (desktop) Modifier.widthIn(max = DESKTOP_CARD_MAX_WIDTH_DP.dp) else Modifier)
                        .fillMaxWidth()
                        .cardFaceAspectRatio(),
                    badgeText = badgeText,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    enabled = enabled,
                    contextMenu = contextMenu,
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
        Text(
            text = card.name ?: stringResource(Res.string.deckbuilder_unknown_card),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, start = 2.dp, end = 2.dp),
        )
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
            text = stringResource(Res.string.deckbuilder_pool_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(Res.string.action_retry))
        }
    }
}



