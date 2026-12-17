// 组牌器抽屉（V57，V60/P0 收敛）：常驻底部——「当前牌组」标题行 + 角色槽 + 行动牌聚合 + 标题行右侧「⋯」菜单。
// 高度口径：内容少时按内容高，内容多时封顶容器高 × 0.77（纯函数，单测锁死）；不再常驻操作栏。
// 交互（V60/P0）：角色槽点卡面 = 移出角色、行动牌点卡面 = −1、点张数角标 = 清叠、长按 = 详情；
// 「+1 / 搜索 / 排序」留在下方卡池，抽屉只负责「看当前牌组 + 减牌」。
// ⚠️ 行动牌区用「固定高度 + verticalScroll Column + 手工分行」：sheet 内放 LazyGrid 在工程里没有先例，
// 一副牌最多 30 种，手排的代价可忽略，不去冒嵌套滚动的险。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.card_type_action
import com.gigi.tcg.shared.generated.card_type_character
import com.gigi.tcg.shared.generated.cd_deckbuilder_empty_slot
import com.gigi.tcg.shared.generated.deckbuilder_action_count
import com.gigi.tcg.shared.generated.deckbuilder_action_layout_flat
import com.gigi.tcg.shared.generated.deckbuilder_cards_unavailable
import com.gigi.tcg.shared.generated.deckbuilder_clear
import com.gigi.tcg.shared.generated.deckbuilder_export_image
import com.gigi.tcg.shared.generated.deckbuilder_generate_code
import com.gigi.tcg.shared.generated.deckbuilder_import_image
import com.gigi.tcg.shared.generated.deckbuilder_import_title
import com.gigi.tcg.shared.generated.deckbuilder_more_actions
import com.gigi.tcg.shared.generated.deckbuilder_redo
import com.gigi.tcg.shared.generated.deckbuilder_removed_after_role
import com.gigi.tcg.shared.generated.deckbuilder_role_count
import com.gigi.tcg.shared.generated.deckbuilder_undo
import com.gigi.tcg.shared.generated.my_deck_card_count_prefix
import com.gigi.tcg.shared.generated.deck_context_remove_one
import com.gigi.tcg.shared.generated.deck_context_remove_role
import com.gigi.tcg.shared.generated.deck_context_view_detail
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gigi.tcg.domain.deck.ActionStack
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.actionStacks
import com.gigi.tcg.ui.components.ContextMenuItem
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp

/** 抽屉收起态高度（手柄 48 + 标题行 48）= 96dp */
internal val DRAWER_PEEK_HEIGHT = 96.dp

/** 抽屉收起态的顶边圆角；展开过程中由 DeckSheetShape 连续收到 0dp */
internal val DRAWER_TOP_CORNER = 28.dp

/** 抽屉自己的标题行高度（手柄由 BottomSheetScaffold 画） */
private const val DRAWER_TITLE_BAR_HEIGHT_DP = 48f
private val DRAWER_ROW_PADDING = 16.dp

/** 计数胶囊左右内边距（与 CountChip 内 padding 保持一致，用于宽度预算） */
private val CHIP_H_PADDING = 5.dp

/** 标题行右侧单个图标按钮占位（M3 IconButton 最小交互尺寸 48dp） */
private val ICON_SLOT = 48.dp

/** 抽屉里行动牌聚合的列数（与卡组导出图的 6 列同一节奏） */
internal const val DRAWER_ACTION_COLUMNS: Int = 6

/** 行动牌展示：合并同名牌 / 平铺逐张 */
internal enum class DeckActionLayout { Merged, Flat }

/**
 * 抽屉行动牌的展示序列：
 * - [DeckActionLayout.Merged]：每个牌种一格，id 升序；
 * - [DeckActionLayout.Flat]：逐张展开，同名牌相邻；顺序仍走 [actionStacks]，与合并态/分享码一致。
 */
internal fun actionTiles(draft: DeckDraft, layout: DeckActionLayout): List<Int> =
    when (layout) {
        DeckActionLayout.Merged -> actionStacks(draft).map { it.id }
        DeckActionLayout.Flat -> actionStacks(draft).flatMap { stack -> List(stack.count) { stack.id } }
    }

internal const val DRAWER_ROLE_SLOT_WIDTH_DP = 68f
private val DRAWER_ROLE_SLOT_WIDTH = DRAWER_ROLE_SLOT_WIDTH_DP.dp
private val DRAWER_ROLE_GAP = 8.dp
private val DRAWER_ACTION_GAP = 6.dp

/** 行动牌格可接受的最小宽（dp）：低于它视为溢出；桌面宽窗卡面再夹到 [DESKTOP_CARD_MAX_WIDTH_DP] */
internal const val DRAWER_ACTION_MIN_ITEM_WIDTH_DP = 44f

/** 只看抽屉真正会重组的字段：切 Tab / 改筛选不应让收起态抽屉跟着重算 30 张牌。 */
@Immutable
internal data class DeckDrawerUiState(
    val draft: DeckDraft,
    val cards: Map<Int, DeckCard>,
    val roleWikiIndex: Map<String, Long>,
    val resolving: Boolean,
    val resolveFailed: Boolean,
    val autoRemovedCount: Int,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val busy: Boolean,
    val isBlank: Boolean,
    val canProduce: Boolean,
    /** 导出图片门槛（有牌即可，不必满编）；缺省跟 [canProduce] 同值，只读卡组这类满编场景不受影响 */
    val canExportImage: Boolean = canProduce,
    val readOnly: Boolean = false,
)

/** 抽屉内容。收起态只露出标题行（= peek 高度），展开后中间区域可滚动；「导入 / 生成 / 导出 / 清空」收进标题行右侧菜单。
 * [onExpand]：点标题行展开（仅手机底部抽屉需要）；桌面右侧常驻面板传 null，标题行不再可点。
 */
@Composable
internal fun DeckDrawer(
    state: DeckDrawerUiState,
    actionLayout: DeckActionLayout,
    exporting: Boolean,
    modifier: Modifier = Modifier,
    scrollResetToken: Int = 0,
    onExpand: (() -> Unit)? = null,
    onImport: () -> Unit,
    onPickImage: () -> Unit,
    onClear: () -> Unit,
    onGenerateCode: () -> Unit,
    onExportImage: () -> Unit,
    onToggleActionLayout: () -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveRole: (Int) -> Unit,
    onRemoveOne: (Int) -> Unit,
    onRemoveAll: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    val draft = state.draft
    val stacks = actionStacks(draft)
    val tiles = actionTiles(draft, actionLayout)
    val bodyScrollState = rememberScrollState()
    // 导入成功后回到第一张：抽屉常驻，滚动位置不会自己复位
    LaunchedEffect(scrollResetToken) {
        if (scrollResetToken > 0) bodyScrollState.scrollTo(0)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxSize(),
    ) {
        DrawerTitleRow(
            state = state,
            actionLayout = actionLayout,
            exporting = exporting,
            onExpand = onExpand,
            onImport = onImport,
            onPickImage = onPickImage,
            onClear = onClear,
            onGenerateCode = onGenerateCode,
            onExportImage = onExportImage,
            onToggleActionLayout = onToggleActionLayout,
            onUndo = onUndo,
            onRedo = onRedo,
        )
        // 进度条恒定占 4dp：显示/隐藏只切换槽内可见性，不改变下方布局高度
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
        ) {
            if (state.resolving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxSize())
            }
        }
        // 正文常驻组合：拖动 sheet 时内容一直在，不会出现「收到一半列表突然消失」的空板
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(bodyScrollState),
        ) {
            DeckSectionTitle(stringResource(Res.string.card_type_character))
            RoleSlots(
                draft = draft,
                cards = state.cards,
                roleWikiIndex = state.roleWikiIndex,
                readOnly = state.readOnly,
                onOpenCard = onOpenCard,
                onRemoveRole = onRemoveRole,
            )
            if (state.autoRemovedCount > 0) {
                Text(
                    text = stringResource(Res.string.deckbuilder_removed_after_role, state.autoRemovedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = DRAWER_ROW_PADDING, vertical = 2.dp),
                )
            }
            DeckSectionTitle(stringResource(Res.string.card_type_action))
            if (actionLayout == DeckActionLayout.Merged) {
                ActionStackGrid(
                    stacks = stacks,
                    cards = state.cards,
                    readOnly = state.readOnly,
                    onOpenCard = onOpenCard,
                    onRemoveOne = onRemoveOne,
                    onRemoveAll = onRemoveAll,
                )
            } else {
                ActionTileGrid(
                    tiles = tiles,
                    cards = state.cards,
                    readOnly = state.readOnly,
                    onOpenCard = onOpenCard,
                    onRemoveOne = onRemoveOne,
                )
            }
            if (state.resolveFailed) {
                // P1：重试入口只留在卡池（一个页面只给一个可点的重试），抽屉这里只做说明
                ResolveFailedRow()
            }
        }
    }
}

/**
 * 标题行（48dp）：整行可点展开。左侧两个计数胶囊（角色牌 / 行动牌，始终是牌组总数，
 * 不随筛选 / 排序变化），右侧 undo → redo → ⋯。不再放「当前牌组」这类零信息量标题。
 */
@Composable
private fun DrawerTitleRow(
    state: DeckDrawerUiState,
    actionLayout: DeckActionLayout,
    exporting: Boolean,
    onExpand: (() -> Unit)?,
    onImport: () -> Unit,
    onPickImage: () -> Unit,
    onClear: () -> Unit,
    onGenerateCode: () -> Unit,
    onExportImage: () -> Unit,
    onToggleActionLayout: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    val draft = state.draft
    val roleCount = draft.roleIds.size
    val actionCount = draft.actionIds.size
    val canProduce = state.canProduce
    // 导出图片与生成分享码门槛不同：图只要草稿里有一张牌就能导（缺的格子画虚线），
    // 分享码必须满编（服务端校验）。两个开关分别喂给下方两个菜单项。
    val canExportImage = state.canExportImage
    val busy = state.busy
    val canClear = !state.isBlank
    val canUndo = state.canUndo && !busy && !state.resolving
    val canRedo = state.canRedo && !busy && !state.resolving
    var menuOpen by remember { mutableStateOf(false) }
    val actionLayoutSelected = actionLayout == DeckActionLayout.Flat
    val actionLayoutSelectedBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val roleLabel = stringResource(Res.string.deckbuilder_role_count, roleCount, DECK_ROLE_LIMIT)
    val actionLabel = stringResource(Res.string.deckbuilder_action_count, actionCount, DECK_ACTION_LIMIT)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val chipStyle = MaterialTheme.typography.labelSmall
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(DRAWER_TITLE_BAR_HEIGHT_DP.dp)
            .then(
                if (onExpand != null) {
                    Modifier.clickable(onClick = onExpand)
                } else {
                    Modifier
                },
            )
            .padding(start = DRAWER_ROW_PADDING, end = 4.dp),
    ) {
        // 类型文案优先：放不下时（英文 / 窄屏）才退回纯数字，全称仍留给读屏
        val showTypeText = remember(roleLabel, actionLabel, maxWidth, state.readOnly) {
            with(density) {
                val chipsWidth = measurer.measure(roleLabel, chipStyle, maxLines = 1).size.width +
                    measurer.measure(actionLabel, chipStyle, maxLines = 1).size.width +
                    (CHIP_H_PADDING * 2 + 4.dp).roundToPx()
                val iconSlots = if (state.readOnly) 1 else 3
                val iconsWidth = (ICON_SLOT * iconSlots + 2.dp * iconSlots).roundToPx()
                chipsWidth + iconsWidth <= maxWidth.toPx()
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CountChip(
                    text = if (showTypeText) roleLabel else "$roleCount/$DECK_ROLE_LIMIT",
                    contentDescription = roleLabel,
                    done = roleCount == DECK_ROLE_LIMIT,
                )
                CountChip(
                    text = if (showTypeText) actionLabel else "$actionCount/$DECK_ACTION_LIMIT",
                    contentDescription = actionLabel,
                    done = actionCount == DECK_ACTION_LIMIT,
                )
            }
            if (exporting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            if (!state.readOnly) {
                IconButton(onClick = onUndo, enabled = canUndo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = stringResource(Res.string.deckbuilder_undo),
                    )
                }
                IconButton(onClick = onRedo, enabled = canRedo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = stringResource(Res.string.deckbuilder_redo),
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(Res.string.deckbuilder_more_actions),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.deckbuilder_import_title)) },
                        onClick = {
                            menuOpen = false
                            onImport()
                        },
                        // 只读态保留入口，但导入会覆盖战绩卡组：可见不可用
                        enabled = !state.readOnly && !busy,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.deckbuilder_import_image)) },
                        onClick = {
                            menuOpen = false
                            onPickImage()
                        },
                        enabled = !state.readOnly && !busy,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.deckbuilder_generate_code)) },
                        onClick = {
                            menuOpen = false
                            onGenerateCode()
                        },
                        enabled = canProduce && !busy && !exporting,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.deckbuilder_export_image)) },
                        onClick = {
                            menuOpen = false
                            onExportImage()
                        },
                        enabled = canExportImage && !busy && !exporting,
                    )
                    DropdownMenuItem(
                        // 勾选态与排序菜单统一：只留底色，不加勾选图标
                        modifier = if (actionLayoutSelected) {
                            Modifier.background(actionLayoutSelectedBg)
                        } else {
                            Modifier
                        },
                        text = { Text(stringResource(Res.string.deckbuilder_action_layout_flat)) },
                        onClick = {
                            menuOpen = false
                            onToggleActionLayout()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(Res.string.deckbuilder_clear),
                                color = if (state.readOnly) {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onClear()
                        },
                        enabled = canClear && !busy && !state.readOnly,
                    )
                }
            }
        }
    }
}

@Composable
private fun CountChip(text: String, contentDescription: String, done: Boolean) {
    // 不用语义色（胜 / 负 / 鎏金）作底：那是「只能作前景」的闸门；满编强调走 M3 容器色，两主题自动适配
    val container = if (done) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = if (done) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = content,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 5.dp, vertical = 3.dp)
            .semantics { this.contentDescription = text },
    )
}

/** 角色槽：恒三格，每格 68dp；整组居中，贴近导出图的三张角色卡布局 */
@Composable
private fun RoleSlots(
    draft: DeckDraft,
    cards: Map<Int, DeckCard>,
    roleWikiIndex: Map<String, Long>,
    readOnly: Boolean,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveRole: (Int) -> Unit,
) {
    val emptyLabel = stringResource(Res.string.cd_deckbuilder_empty_slot)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DRAWER_ROW_PADDING),
        horizontalArrangement = Arrangement.spacedBy(DRAWER_ROLE_GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top,
    ) {
        draft.roleIds.forEach { id ->
            RoleSlot(
                id = id,
                cards = cards,
                roleWikiIndex = roleWikiIndex,
                readOnly = readOnly,
                onOpenCard = onOpenCard,
                onRemoveRole = onRemoveRole,
                modifier = Modifier.width(DRAWER_ROLE_SLOT_WIDTH),
            )
        }
        // 草稿经 importDeck 校验不会超过 3 张，仍夹住下限：repeat 负数会直接抛异常
        repeat((DECK_ROLE_LIMIT - draft.roleIds.size).coerceAtLeast(0)) {
            EmptyRoleSlot(
                modifier = Modifier
                    .width(DRAWER_ROLE_SLOT_WIDTH)
                    .cardFaceAspectRatio(),
                label = emptyLabel,
            )
        }
    }
}

/** 角色卡：点卡面移出（右上角 × 只是可见提示，整张卡都可点），长按有 wiki 时进详情 */
@Composable
private fun RoleSlot(
    id: Int,
    cards: Map<Int, DeckCard>,
    roleWikiIndex: Map<String, Long>,
    readOnly: Boolean,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveRole: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val card = cards[id] ?: unknownDeckCard(id)
    val openDetail = (card.wikiContentId ?: roleWikiIndex[card.name])?.let { { onOpenCard(card) } }
    // P2-6 桌面右键：移出角色 / 查看详情，动作复用原点击与长按回调
    val removeLabel = stringResource(Res.string.deck_context_remove_role)
    val detailLabel = stringResource(Res.string.deck_context_view_detail)
    val menu = remember(readOnly, openDetail != null, removeLabel, detailLabel) {
        listOf(
            ContextMenuItem(
                label = removeLabel,
                enabled = !readOnly,
                onClick = { onRemoveRole(id) },
            ),
            ContextMenuItem(
                label = detailLabel,
                enabled = openDetail != null,
                onClick = { openDetail?.invoke() },
            ),
        )
    }
    Column(modifier = modifier) {
        Box {
            DeckCardFace(
                card = card,
                modifier = Modifier
                    .fillMaxWidth()
                    .cardFaceAspectRatio(),
                onClick = if (readOnly) openDetail else { { onRemoveRole(id) } },
                onLongClick = openDetail,
                contextMenu = menu,
            )
            if (!readOnly) {
                Text(
                    text = stringResource(Res.string.my_deck_card_count_prefix),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f))
                        .padding(horizontal = 4.dp),
                )
            }
        }
        val name = card.name
        if (name != null) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 1.dp),
            )
        }
    }
}

/** 行动牌聚合：按 id 升序（与分享码内顺序一致），每格一张卡 + 张数角标 */
@Composable
private fun ActionStackGrid(
    stacks: List<ActionStack>,
    cards: Map<Int, DeckCard>,
    readOnly: Boolean,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveOne: (Int) -> Unit,
    onRemoveAll: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DRAWER_ROW_PADDING),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = cardColumns(
                availableWidthDp = maxWidth.value,
                minItemWidthDp = DRAWER_ACTION_MIN_ITEM_WIDTH_DP,
                maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                gapDp = DRAWER_ACTION_GAP.value,
                maxColumns = DRAWER_ACTION_COLUMNS,
            )
            val perItemDp = cardItemWidthDp(
                availableWidthDp = maxWidth.value,
                columns = columns,
                minItemWidthDp = DRAWER_ACTION_MIN_ITEM_WIDTH_DP,
                maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                gapDp = DRAWER_ACTION_GAP.value,
            )
            // 🔴 必须是 Column：BoxWithConstraints 的 scope 是 BoxScope，直接塞多个 Row 会全部
            // 叠在同一个原点上（只有 1 行时看不出来，行动牌 3 列 8~10 行时就是一片糊）。
            Column(verticalArrangement = Arrangement.spacedBy(DRAWER_ACTION_GAP)) {
                stacks.chunked(columns).forEach { rowStacks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DRAWER_ACTION_GAP, Alignment.CenterHorizontally),
                    ) {
                        rowStacks.forEach { stack ->
                            SlotCell(
                                id = stack.id,
                                count = stack.count,
                                cards = cards,
                                readOnly = readOnly,
                                onOpenCard = onOpenCard,
                                onRemoveOne = onRemoveOne,
                                onRemoveAll = onRemoveAll,
                                modifier = Modifier
                                    .width(perItemDp.dp)
                                    .cardFaceAspectRatio(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 行动牌平铺：按 [tiles] 逐张展示（同名牌相邻），6 列、无角标；点卡面 −1，长按详情。
 * 没有角标入口 ⇒ 平铺态不能一次清空同名牌，见报告 Q6-A。
 */
@Composable
private fun ActionTileGrid(
    tiles: List<Int>,
    cards: Map<Int, DeckCard>,
    readOnly: Boolean,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveOne: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DRAWER_ROW_PADDING),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = cardColumns(
                availableWidthDp = maxWidth.value,
                minItemWidthDp = DRAWER_ACTION_MIN_ITEM_WIDTH_DP,
                maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                gapDp = DRAWER_ACTION_GAP.value,
                maxColumns = DRAWER_ACTION_COLUMNS,
            )
            val perItemDp = cardItemWidthDp(
                availableWidthDp = maxWidth.value,
                columns = columns,
                minItemWidthDp = DRAWER_ACTION_MIN_ITEM_WIDTH_DP,
                maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                gapDp = DRAWER_ACTION_GAP.value,
            )
            // 同 ActionStackGrid：BoxScope 里多行会叠在原点，必须包 Column。
            Column(verticalArrangement = Arrangement.spacedBy(DRAWER_ACTION_GAP)) {
                tiles.chunked(columns).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DRAWER_ACTION_GAP, Alignment.CenterHorizontally),
                    ) {
                        rowTiles.forEach { id ->
                            SlotCell(
                                id = id,
                                cards = cards,
                                readOnly = readOnly,
                                onOpenCard = onOpenCard,
                                onRemoveOne = onRemoveOne,
                                modifier = Modifier
                                    .width(perItemDp.dp)
                                    .cardFaceAspectRatio(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 一格：有资料画卡面，没资料按「未知卡牌」占位——格子必须存在，否则整行 weight 失衡。
 * V60/P0：点卡面 = −1（行动牌） / 移出（角色）；长按 = 详情；行动牌张数角标可点，清空这一叠。
 */
@Composable
private fun SlotCell(
    id: Int,
    cards: Map<Int, DeckCard>,
    readOnly: Boolean,
    onOpenCard: (DeckCard) -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onRemoveOne: ((Int) -> Unit)? = null,
    onRemoveAll: ((Int) -> Unit)? = null,
) {
    val card = cards[id] ?: unknownDeckCard(id)
    val badge = if (count != null) {
        stringResource(Res.string.my_deck_card_count_prefix) + count
    } else {
        null
    }
    val openDetail = if (readOnly) {
        { onOpenCard(card) }
    } else {
        card.wikiContentId?.let { { onOpenCard(card) } }
    }
    // P2-6 桌面右键：减一张 / 清空这一叠（有张数时才有）/ 查看详情，动作全部复用既有回调
    val removeOneLabel = stringResource(Res.string.deck_context_remove_one)
    val clearLabel = stringResource(Res.string.deckbuilder_clear)
    val detailLabel = stringResource(Res.string.deck_context_view_detail)
    val menu = remember(readOnly, count, onRemoveOne, onRemoveAll, openDetail != null) {
        buildList {
            add(
                ContextMenuItem(
                    label = removeOneLabel,
                    enabled = !readOnly && onRemoveOne != null,
                    onClick = { onRemoveOne?.invoke(id) },
                ),
            )
            if (count != null && onRemoveAll != null) {
                add(
                    ContextMenuItem(
                        label = clearLabel,
                        enabled = !readOnly,
                        onClick = { onRemoveAll(id) },
                    ),
                )
            }
            add(
                ContextMenuItem(
                    label = detailLabel,
                    enabled = openDetail != null,
                    onClick = { openDetail?.invoke() },
                ),
            )
        }
    }
    DeckCardFace(
        card = card,
        modifier = modifier,
        badgeText = badge,
        onClick = if (readOnly) openDetail else onRemoveOne?.let { remove -> { remove(id) } },
        onLongClick = openDetail,
        onCountClick = if (readOnly) null else onRemoveAll?.let { removeAll -> { removeAll(id) } },
        contextMenu = menu,
    )
}

/** 抽屉小节标题（角色牌 / 行动牌）：整行居中，贴近导出图的分区标题 */
@Composable
private fun DeckSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DRAWER_ROW_PADDING, vertical = 8.dp),
    )
}

/** 卡面资料没拿全时的说明（P1：可点重试只在卡池，抽屉不再给第二个入口） */
@Composable
private fun ResolveFailedRow() {
    Text(
        text = stringResource(Res.string.deckbuilder_cards_unavailable),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DRAWER_ROW_PADDING),
    )
}
