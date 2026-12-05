// 组牌器抽屉（V57）：常驻底部——「当前牌组」计数行 + 角色槽 + 行动牌聚合 + 操作栏。
// 高度口径照胜冠之试页的 dock：收起 = 手柄 + 标题行（dockPeekHeightDp），展开 = 容器高 × 比例（纯函数，单测锁死）。
// ⚠️ 行动牌区用「固定高度 + verticalScroll Column + 手工分行」：sheet 内放 LazyGrid 在工程里没有先例，
// 一副牌最多 30 种，手排的代价可忽略，不去冒嵌套滚动的险。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.style.TextAlign
import com.gigi.tcg.R
import com.gigi.tcg.domain.deck.ActionStack
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.actionStacks
import com.gigi.tcg.ui.screens.my.DOCK_HANDLE_HEIGHT_DP
import com.gigi.tcg.ui.screens.my.DOCK_TITLE_BAR_HEIGHT_DP
import com.gigi.tcg.ui.screens.my.MyRowHorizontalPadding
import com.gigi.tcg.ui.screens.my.MySectionTitle

/** 抽屉展开态整块（含手柄）占容器高的比例：角色槽 + 行动牌聚合 + 操作栏比胜冠 dock 需要更多空间 */
internal const val DRAWER_EXPANDED_HEIGHT_FRACTION: Float = 0.78f

/** 抽屉里行动牌聚合的列数（与卡组导出图的 6 列同一节奏） */
internal const val DRAWER_ACTION_COLUMNS: Int = 6

private val DRAWER_ROLE_GAP = 8.dp
private val DRAWER_ACTION_GAP = 6.dp

/**
 * 抽屉内容列高度（**不含手柄**，手柄由 BottomSheetDefaults.DragHandle 自己画）：
 * `容器高 × 比例 − 手柄高`，下限取标题行高 —— 极矮容器（分屏 / 悬浮窗）下不至于连标题都看不见。
 */
internal fun drawerContentHeightDp(containerHeightDp: Float): Dp =
    (containerHeightDp * DRAWER_EXPANDED_HEIGHT_FRACTION - DOCK_HANDLE_HEIGHT_DP)
        .coerceAtLeast(DOCK_TITLE_BAR_HEIGHT_DP)
        .dp

/**
 * 抽屉内容。收起态只露出标题行（= peek 高度），展开后中间区域可滚动、操作栏恒在抽屉底部。
 * [onExpand]：点标题行展开（抽屉既是面板也是入口，收起态也要能一键展开）。
 */
@Composable
internal fun DeckDrawer(
    state: DeckBuilderUiState,
    exporting: Boolean,
    onExpand: () -> Unit,
    onImport: () -> Unit,
    onClear: () -> Unit,
    onGenerateCode: () -> Unit,
    onExportImage: () -> Unit,
    onRetryResolve: () -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveRole: (Int) -> Unit,
    onRemoveOne: (Int) -> Unit,
    onRemoveAll: (Int) -> Unit,
) {
    val draft = state.draft
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(drawerContentHeightDp(maxHeight.value)),
        ) {
            DrawerTitleRow(
                roleCount = draft.roleIds.size,
                actionCount = draft.actionIds.size,
                onExpand = onExpand,
            )
            if (state.resolving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                MySectionTitle(stringResource(R.string.card_type_character))
                RoleSlots(
                    draft = draft,
                    cards = state.cards,
                    onOpenCard = onOpenCard,
                    onRemoveRole = onRemoveRole,
                )
                MySectionTitle(stringResource(R.string.card_type_action))
                val stacks = actionStacks(draft)
                if (stacks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.deckbuilder_empty_deck),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = MyRowHorizontalPadding, vertical = 4.dp),
                    )
                } else {
                    ActionStackGrid(
                        stacks = stacks,
                        cards = state.cards,
                        onOpenCard = onOpenCard,
                        onRemoveOne = onRemoveOne,
                        onRemoveAll = onRemoveAll,
                    )
                }
                if (state.resolveFailed) {
                    ResolveFailedRow(onRetry = onRetryResolve)
                }
            }
            DrawerActionBar(
                canClear = !state.isBlank,
                busy = state.busy,
                canProduce = state.canProduce,
                exporting = exporting,
                onImport = onImport,
                onClear = onClear,
                onGenerateCode = onGenerateCode,
                onExportImage = onExportImage,
            )
        }
    }
}

/** 标题行（48dp，与 dock 标题栏同高）：左「当前牌组」，右两个计数胶囊；满编时胶囊换成 secondaryContainer 强调 */
@Composable
private fun DrawerTitleRow(roleCount: Int, actionCount: Int, onExpand: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_TITLE_BAR_HEIGHT_DP.dp)
            .clickable(onClick = onExpand)
            .padding(horizontal = MyRowHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.deckbuilder_current_deck),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CountChip(
            text = stringResource(R.string.deckbuilder_role_count, roleCount, DECK_ROLE_LIMIT),
            done = roleCount == DECK_ROLE_LIMIT,
        )
        CountChip(
            text = stringResource(R.string.deckbuilder_action_count, actionCount, DECK_ACTION_LIMIT),
            done = actionCount == DECK_ACTION_LIMIT,
        )
    }
}

@Composable
private fun CountChip(text: String, done: Boolean) {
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
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** 角色槽：恒三格（真三等分），不足三张补虚线空位 */
@Composable
private fun RoleSlots(
    draft: DeckDraft,
    cards: Map<Int, DeckCard>,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveRole: (Int) -> Unit,
) {
    val emptyLabel = stringResource(R.string.cd_deckbuilder_empty_slot)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MyRowHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(DRAWER_ROLE_GAP),
    ) {
        draft.roleIds.forEach { id ->
            SlotCell(
                id = id,
                cards = cards,
                onOpenCard = onOpenCard,
                onRemoveOne = onRemoveRole,
                modifier = Modifier
                    .weight(1f)
                    .cardFaceAspectRatio(),
            )
        }
        // 草稿经 importDeck 校验不会超过 3 张，仍夹住下限：repeat 负数会直接抛异常
        repeat((DECK_ROLE_LIMIT - draft.roleIds.size).coerceAtLeast(0)) {
            EmptyRoleSlot(
                modifier = Modifier
                    .weight(1f)
                    .cardFaceAspectRatio(),
                label = emptyLabel,
            )
        }
    }
}

/** 行动牌聚合：按 id 升序（与分享码内顺序一致），每格一张卡 + 张数角标 */
@Composable
private fun ActionStackGrid(
    stacks: List<ActionStack>,
    cards: Map<Int, DeckCard>,
    onOpenCard: (DeckCard) -> Unit,
    onRemoveOne: (Int) -> Unit,
    onRemoveAll: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MyRowHorizontalPadding),
    ) {
        stacks.chunked(DRAWER_ACTION_COLUMNS).forEach { rowStacks ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DRAWER_ACTION_GAP),
            ) {
                rowStacks.forEach { stack ->
                    SlotCell(
                        id = stack.id,
                        count = stack.count,
                        cards = cards,
                        onOpenCard = onOpenCard,
                        onRemoveOne = onRemoveOne,
                        onRemoveAll = onRemoveAll,
                        modifier = Modifier
                            .weight(1f)
                            .cardFaceAspectRatio(),
                    )
                }
                // 末行不足 6 格补空位，否则 weight 会把剩下的牌拉宽、列不对齐（同 CardGroup 的处理）
                repeat(DRAWER_ACTION_COLUMNS - rowStacks.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(DRAWER_ACTION_GAP))
        }
    }
}

/**
 * 一格：有资料画卡面（有详情入口才可点），没资料按「未知卡牌」占位——格子必须存在，否则整行 weight 失衡。
 * V58 起长按移除一张（角色 = 取消该角色；行动牌 = 只减 1）；行动牌的张数角标可点，清空这一叠。
 */
@Composable
private fun SlotCell(
    id: Int,
    cards: Map<Int, DeckCard>,
    onOpenCard: (DeckCard) -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onRemoveOne: ((Int) -> Unit)? = null,
    onRemoveAll: ((Int) -> Unit)? = null,
) {
    val card = cards[id] ?: unknownDeckCard(id)
    DeckCardFace(
        card = card,
        modifier = modifier,
        count = count,
        onClick = if (card.wikiContentId != null) {
            { onOpenCard(card) }
        } else {
            null
        },
        onLongClick = onRemoveOne?.let { remove -> { remove(id) } },
        onCountClick = onRemoveAll?.let { removeAll -> { removeAll(id) } },
    )
}

/**
 * 操作栏：恒在抽屉底部（不随中间区域滚动）。
 * 第一行 导入 / 清空（清空只在有牌时可点、解码在途时整体禁点防重复提交）；
 * 第二行 生成分享码 / 导出卡组图（V59）：未满编（3 角色 + 30 张）时禁用并给一行提示。
 */
@Composable
private fun DrawerActionBar(
    canClear: Boolean,
    busy: Boolean,
    canProduce: Boolean,
    exporting: Boolean,
    onImport: () -> Unit,
    onClear: () -> Unit,
    onGenerateCode: () -> Unit,
    onExportImage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MyRowHorizontalPadding, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.deckbuilder_import))
            }
            TextButton(onClick = onClear, enabled = canClear && !busy, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.deckbuilder_clear))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onGenerateCode,
                enabled = canProduce && !busy && !exporting,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.deckbuilder_generate_code), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onExportImage,
                enabled = canProduce && !busy && !exporting,
                modifier = Modifier.weight(1f),
            ) {
                if (exporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.deckbuilder_export_image), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!canProduce) {
            Text(
                text = stringResource(R.string.deckbuilder_incomplete_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}

/** 卡面资料没拿全时的提示 + 重试（目录请求失败不升级成页面错误态） */
@Composable
private fun ResolveFailedRow(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MyRowHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.deckbuilder_cards_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}
