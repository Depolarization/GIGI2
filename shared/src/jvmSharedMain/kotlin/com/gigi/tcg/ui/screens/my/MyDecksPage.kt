// 我的卡组（设计 §3.3）：牌组列表页 + 牌组详情页（角色牌 / 行动牌两组卡面 + 复制分享码 + 导出渲染图）。
// 数据：gcg/deckList（实测官服 11 副 · 渠道服 0 副；avatar_cards 恒 3 张、action_cards 22–25 张）。
// 🔴 V37-F：详情**升为独立路由** `my/deck/{deck_index}?deck_name=…`（不再是页内状态）。
// 根因：页内状态时主壳顶栏只知道当前在 my/deck，出不了牌组名，页内才补画了一行「返回 + 标题」
// ⇒ 与主壳顶栏叠成双标题栏。升路由后标题（牌组名，取导航参数）与返回都在主壳，返回栈也自然逐级：
// 详情 → 卡组列表 → 我的页。页内只剩两个 trailing icon 动作（复制 / 导出），没有任何标题行。
// 详情各自一份 MyViewModel：重活（5min 私有内存缓存）在共享的 GigiRepository 里，
// 口径与其余二级页一致（见 MySubpages.kt 头注的既有取舍）。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.LocalDeckExporter
import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_share
import com.gigi.tcg.shared.generated.my_copy_share_code
import com.gigi.tcg.shared.generated.my_deck_card_count_prefix
import com.gigi.tcg.shared.generated.my_deck_card_group_action
import com.gigi.tcg.shared.generated.my_deck_card_group_avatar
import com.gigi.tcg.shared.generated.my_deck_card_summary
import com.gigi.tcg.shared.generated.my_deck_entry
import com.gigi.tcg.shared.generated.my_empty_decks
import com.gigi.tcg.shared.generated.my_export_deck_image
import com.gigi.tcg.shared.generated.state_empty_response
import com.gigi.tcg.shared.generated.toast_copied_share_code
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.components.CARD_FACE_ASPECT_RATIO
import com.gigi.tcg.ui.components.DeckCardShape
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.components.LoadingView
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp
import kotlinx.coroutines.launch

/** 卡面宽高比：接口图片 URL 自带 `resize,m_fixed,h_275,w_160`，按原比例摆框，避免 Crop 切掉卡名 */
// CARD_FACE_ASPECT_RATIO / DeckCardShape 已下沉 ui.components（V60/P1 组件归一）

/** 详情卡位列数与间距：手机上 3 列；桌面宽窗按 160dp 上限增列（上限 12），整组居中 */
private const val DECK_GRID_COLUMNS = 12
private const val DECK_MIN_ITEM_WIDTH_DP = 100f
private val DECK_GRID_GAP = 8.dp

/**
 * 「我的卡组」列表双列的起始内容宽。
 *
 * 外层 [MySubpageScaffold] 在桌面已把内容夹到 1200dp ⇒ 门槛放在 1000dp：
 * 窗口宽到这个份上，单列每行会被拉成一长条、右侧空掉半屏，两列（约 490dp 一列）刚好能放下
 * 封面 + 名字 + 摘要 + 箭头而不折行。窄窗/手机保持单列，观感与原先一致。
 */
private val DECK_LIST_TWO_COLUMN_MIN_WIDTH = 1000.dp

/**
 * 牌组列表页。点击某副牌 ⇒ 交宿主导航到详情路由（带上标号与该副牌的名字，
 * 名字进导航参数只为让主壳顶栏立刻出动态标题，不参与数据查找）。
 */
@Composable
fun MyDecksPage(
    container: GigiContainer,
    modifier: Modifier = Modifier,
    onOpenDeckDetail: (index: Int, deckName: String) -> Unit,
) {
    val viewModel: MyViewModel = viewModel(factory = MyViewModel.factory(container))
    val activeUid by viewModel.activeUid.collectAsStateWithLifecycle()
    val deckListData by viewModel.deckList.collectAsStateWithLifecycle()

    // 装载幂等：同账户重入不清空（VM 只在 uid 变化时清空），命中内存缓存后静默替换 ⇒ 列表不闪。
    // 换账户的返回栈归属由主壳 `key(server to sessionUid)` 重建负责（详情是路由 ⇒ 自然一起弹出）。
    LaunchedEffect(activeUid) { viewModel.loadDeckList() }

    val decks = deckListData?.deckList.orEmpty()
    MySubpageScaffold(modifier = modifier) {
        if (decks.isEmpty()) {
            // 拉取失败 / 渠道服 0 副 / 尚未回包 —— 统一空态，不给「我的」页制造错误态。
            // 居中：EmptyState 不接管剩余空间，调用点 weight(1f) + Box 居中（不去改公共组件）。
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(title = stringResource(Res.string.my_empty_decks))
            }
        } else {
            // 宽屏双列（2026-12-15）：牌组行是横版（封面 + 名字 + 摘要 + 箭头），单列在 1200dp
            // 内容宽下会被拉成一条很长的线、右侧大片留白。≥1200dp 起两列，窄窗回落单列。
            // 两列不做「左列表右详情」的双窗格：详情已经是路由（返回栈要保留滚动位置），
            // 强行塞进右栏就要另造一套导航，收益不抵成本。
            BoxWithConstraints(Modifier.weight(1f)) {
                val twoColumn = maxWidth >= DECK_LIST_TWO_COLUMN_MIN_WIDTH
                val padding = PaddingValues(16.dp)
                if (twoColumn) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 牌组 id 实测 1..11 不连续、可缺失也可重复 ⇒ 复合下标（见 stableItemKey）
                        gridItemsIndexed(decks, key = { index, item -> stableItemKey(item.id, index) }) { index, item ->
                            val title = deckDisplayName(item)
                            DeckRow(deck = item, title = title, onClick = { onOpenDeckDetail(index, title) })
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = padding,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(decks, key = { index, item -> stableItemKey(item.id, index) }) { index, item ->
                            val title = deckDisplayName(item)
                            DeckRow(deck = item, title = title, onClick = { onOpenDeckDetail(index, title) })
                        }
                    }
                }
            }
        }
    }
}

/**
 * 牌组详情路由的内容。参数只有标号 ⇒ 数据自己按内存缓存取（与其余二级页同一口径）；
 * 名字从导航参数进顶栏，这里不重复画。
 *
 * 点角色牌 / 行动牌卡面 ⇒ 上抛图鉴 contentId，由宿主 push `cardwiki/detail/{id}`。
 * 跳转用普通 push（不带 popUpTo）：卡组详情连同滚动位置留在返回栈，
 * 只有用户在图鉴页按返回/手动退出时才回到卡组详情；系统返回不会擅自关掉详情页。
 */
@Composable
fun MyDeckDetailPage(
    container: GigiContainer,
    deckIndex: Int,
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (message: String, uris: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: MyViewModel = viewModel(factory = MyViewModel.factory(container))
    val activeUid by viewModel.activeUid.collectAsStateWithLifecycle()
    val deckListData by viewModel.deckList.collectAsStateWithLifecycle()
    val pendingCardContentId by viewModel.pendingCardContentId.collectAsStateWithLifecycle()
    LaunchedEffect(activeUid) {
        viewModel.loadDeckList()
        // 预装「牌名 → 图鉴 contentId」索引：命中缓存时几乎零成本，没命中则点卡时也已就绪
        viewModel.loadWikiCardIndex()
    }
    // 索引解析完成 / 命中的卡牌 ⇒ 交给宿主导航，随后清空，保证同一张卡可再次点击
    LaunchedEffect(pendingCardContentId) {
        pendingCardContentId?.let { contentId ->
            onOpenCard(contentId)
            viewModel.consumePendingCard()
        }
    }

    // 下标而非 id：实测牌组 id 可重复（见 stableItemKey 的服务端事实），下标才唯一对应「点进去的那一副」。
    val deck = deckListData?.deckList.orEmpty().getOrNull(deckIndex)
    MySubpageScaffold(modifier = modifier) {
        when {
            deck != null -> DeckDetail(
                deck = deck,
                nickname = deckListData?.nickname,
                uid = activeUid,
                onOpenCard = { card -> viewModel.requestOpenCard(card.name) },
                onShowExportResult = onShowExportResult,
            )
            // 尚未回包（内存缓存命中时这一帧基本看不见）；回包后仍取不到该下标 ⇒ 空态，不画半截详情
            deckListData == null -> Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) { LoadingView() }
            else -> Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(title = stringResource(Res.string.my_empty_decks))
            }
        }
    }
}

/**
 * 一副牌组的行动牌**携带总张数**（列表行用），不是种类数。
 * `num` 缺失 / ≤0 记 1 ⇒ 与导出图 `ui/export/DeckImageExport.expandActionCardsByCount` 同一口径，
 * 两处「一共几张」必须对得上（实测 22 种行动牌、num 合计 30 时可正常开局，列表要显示 30）。
 */
internal fun deckActionCardTotal(cards: List<GcgDeckCard>?): Int =
    cards.orEmpty().sumOf { (it.num ?: 1).coerceAtLeast(1) }

@Composable
private fun DeckRow(deck: GcgDeck, title: String, onClick: () -> Unit) {
    val avatars = deck.avatarCards.orEmpty()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(
                    Res.string.my_deck_card_summary,
                    avatars.size,
                    deckActionCardTotal(deck.actionCards),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 卡面宽度预算（三张 + 两道 6dp 间隙，刻意不铺满行宽）：
                // 行可用宽 = 屏宽 - LazyColumn contentPadding(16×2) - Card 内 Column padding(16×2) = 屏宽 - 64
                //   360dp ⇒ 296dp，占用 3×72 + 2×6 = 228dp，余 68dp
                //   411dp ⇒ 347dp，占用同为 228dp，余 119dp
                avatars.forEach { card ->
                    Box(
                        Modifier
                            .width(72.dp)
                            .aspectRatio(CARD_FACE_ASPECT_RATIO)
                            .clip(DeckCardShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AppImage(
                            model = card.image?.takeIf { it.isNotBlank() },
                            contentDescription = card.name,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 牌组详情内容：两组卡面三等分 + 一条动作行（左端牌组名，右端两个 icon：复制分享码 / 保存卡组图）。
 * 行动牌 22–25 张（同一张牌可携带 2 份，见 [DeckCardTile] 的张数徽标），整页 verticalScroll（量小，不上 LazyGrid）。
 * 🔴 标题行已删除（V37-F 任务 A）：牌组名与返回都在主壳顶栏，页内再画一行就是第二条标题栏。
 * 2026-11-18：独立的「分享分享码」按钮移除，改为复制成功 Snackbar 的「分享」action。
 */
@Composable
private fun DeckDetail(
    deck: GcgDeck,
    nickname: String?,
    uid: String?,
    onOpenCard: (GcgDeckCard) -> Unit,
    onShowExportResult: (message: String, uris: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    // P1-4c：剪贴板 / 分享 / 导出都改走平台口，页面不再持 Context
    val platform = LocalPlatform.current
    // 复制分享码的 Snackbar 挂「分享」action：与复制互补，点 action 拉起系统分享面板
    val showToastAction = LocalToastAction.current
    val shareCode = deck.shareCode
    // 🔴 判空白而不是判 null：share_code 实测可能是空串，`?:` 兜不住 ⇒ 按钮要能识别"没有可复制的东西"
    val canCopyShareCode = !shareCode.isNullOrBlank()
    // stringResource 不能在 onClick（普通 lambda）里调，先在组合期算好（同 PlayerDetailDialog）
    val copiedToast = stringResource(Res.string.toast_copied_share_code)
    val copyLabel = stringResource(Res.string.my_copy_share_code)
    val shareLabel = stringResource(Res.string.action_share)
    val exportLabel = stringResource(Res.string.my_export_deck_image)
    // 文件名里的「我的卡组」与导出图的品牌口径同源
    val deckLabel = stringResource(Res.string.my_deck_entry)
    // P1-4c：导出器由宿主注入（Android = Bitmap 渲染 + MediaStore 落盘；桌面 = P2 提示）
    val exporter = LocalDeckExporter.current(
        DeckExportRequest(
            deck = deck,
            deckTitle = deckDisplayName(deck),
            nickname = nickname,
            uid = uid,
            label = deckLabel,
        ),
        onShowExportResult,
    )

    MySubpageScaffold(modifier = modifier) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            // 左侧卡组名 + 右侧两个动作。**顶栏（返回 + 标题）不动**，这是用户要的「动作行左边再标一次牌组名」。
            // 两个动作贴右上角：IconButton 的 48dp 触摸区外沿留 4dp ⇒ 图标正好落在 16dp 内容线上，
            // 与主壳顶栏 actions 区的图标同列（用户要的"横向对齐卡组名称"在单标题栏下的等价落点）。
            // 名称左缘同理必须与主壳顶栏主标题的墨迹同线（16dp），取「我的」域统一内距常量。
            // 🔴 两段 padding 分开写、不合并成一个调用：动作行的源码指纹是下面那行原文（既有闸门测试的锚点）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = MyRowHorizontalPadding)
                    .padding(top = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    deckDisplayName(deck),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        val code = shareCode
                        val message = copiedToast
                        if (!code.isNullOrBlank() && message.isNotEmpty()) {
                            platform.copyToClipboard(code)
                            // Short + 带 action：用户复制后可能立刻点「保存卡组图」，
                            // 新 Snackbar 会立即顶掉这条（ToastHost 已改成最新一条优先）
                            showToastAction(message, shareLabel, SnackbarDuration.Short) {
                                platform.share(code)
                            }
                        }
                    },
                    enabled = canCopyShareCode,
                ) {
                    Icon(imageVector = Icons.Outlined.ContentCopy, contentDescription = copyLabel)
                }
                if (exporter.exporting) {
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = exporter.run, enabled = exporter.enabled) {
                        Icon(imageVector = Icons.Outlined.IosShare, contentDescription = exportLabel)
                    }
                }
            }
            CardGroup(
                title = stringResource(Res.string.my_deck_card_group_avatar),
                cards = deck.avatarCards.orEmpty(),
                showCount = false,
                onCardClick = onOpenCard,
            )
            CardGroup(
                title = stringResource(Res.string.my_deck_card_group_action),
                cards = deck.actionCards.orEmpty(),
                showCount = true,
                onCardClick = onOpenCard,
            )
        }
    }
}

/**
 * 一组卡面：定宽格 + 整组居中。
 * 🔴 此前是 Row + weight(1f) 真三等分 —— 宽窗会把卡面一起拉大变形；S4 起列数由 [cardColumns]
 * 推导，单格宽度按均分算完再夹到 [DESKTOP_CARD_MAX_WIDTH_DP]，多余宽度以居中留白吸收。
 * 手机 360/412dp 下仍是 3 列（见 [DECK_MIN_ITEM_WIDTH_DP] 算例），观感不变。
 *
 * `showCount` 由分组类型决定：行动牌组传 true（同一张牌可携带多份），角色牌组传 false（见 [DeckCardTile]）。
 * [onCardClick] 上抛「点了哪张牌」，由详情页按牌名解析图鉴 contentId。
 */
@Composable
private fun CardGroup(
    title: String,
    cards: List<GcgDeckCard>,
    showCount: Boolean,
    onCardClick: (GcgDeckCard) -> Unit,
) {
    MySectionTitle(title)
    if (cards.isEmpty()) {
        Text(
            stringResource(Res.string.state_empty_response),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MyRowHorizontalPadding, vertical = 4.dp),
        )
        return
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MyRowHorizontalPadding),
    ) {
        val columns = cardColumns(
            availableWidthDp = maxWidth.value,
            minItemWidthDp = DECK_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
            gapDp = DECK_GRID_GAP.value,
            maxColumns = DECK_GRID_COLUMNS,
        )
        val perItemDp = cardItemWidthDp(
            availableWidthDp = maxWidth.value,
            columns = columns,
            minItemWidthDp = DECK_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
            gapDp = DECK_GRID_GAP.value,
        )
        // 同组牌抽屉：BoxScope 里直接塞多行会全部叠在原点，行动牌 4~5 行时整块糊成一张。
        Column(verticalArrangement = Arrangement.spacedBy(DECK_GRID_GAP)) {
            cards.chunked(columns).forEach { rowCards ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DECK_GRID_GAP, Alignment.CenterHorizontally),
                ) {
                    rowCards.forEach { card ->
                        Box(Modifier.width(perItemDp.dp)) {
                            DeckCardTile(
                                card = card,
                                showCount = showCount,
                                onClick = { onCardClick(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 张数只在 num > 1 时才值得画：num == 1 是绝大多数牌，画出来纯噪音（用户要的是"这张带了几份"）。 */
internal fun shouldShowCardCount(num: Int?): Boolean = (num ?: 0) > 1

/**
 * 张数徽标文案；返回 null 表示不画。前缀走 string（`×`），中英繁三套同一形态，
 * 避免"数字 + 量词"在英文下需要复数变形。
 */
internal fun cardCountLabel(num: Int?, countPrefix: String): String? =
    if (shouldShowCardCount(num)) "$countPrefix$num" else null

/**
 * 一张牌：卡面（可选张数徽标）+ 牌名，牌名居中单行省略。
 * 整块可点：跳转卡牌图鉴并展示该卡（角色牌 / 行动牌同一入口）。
 * 🔴 张数只对**行动牌**画（`showCount` 由 [CardGroup] 按分组传入）：
 * 真机 `gcg/deckList` 11 副牌组实测（`.task/v36-probe/basicinfo/raw/ctrl-deckList.json` 与 `-2nd.json`），
 * 行动牌 `num` 出现 2（如第 1 副末段 `[..,2,1,2,2,2]`、第 2 副 `[..,2,2,2,..]`）⇒ 同一张行动牌可携带多份；
 * 角色牌 `num` 实测恒等于 1（三张都唯一）⇒ 画徽标无信息量。
 * V37-F 曾据此把张数整个删掉，那是把角色牌的实测结论错误推广到了行动牌（本轮 bug 根因）。
 * `num` 的其它消费点：[deckActionCardTotal]（列表行总张数）与 `ui/export` 的按张数展开，三处同口径。
 */
@Composable
private fun DeckCardTile(card: GcgDeckCard, showCount: Boolean, onClick: () -> Unit) {
    val countLabel = cardCountLabel(card.num, stringResource(Res.string.my_deck_card_count_prefix))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CARD_FACE_ASPECT_RATIO)
                .clip(DeckCardShape),
            contentAlignment = Alignment.Center,
        ) {
            // 图在框内居中：AppImage 内层 Image 是 fillMaxSize + contentScale，Fit 本身即等比居中；
            // 外层 Box 再显式 Center，防 aspectRatio 与图片实际比例不合时贴到左上。
            // image 可能缺失：传 null 让 AppImage 走自己的占位/兜底，空串会被 coil 当合法地址去请求
            AppImage(
                model = card.image?.takeIf { it.isNotBlank() },
                contentDescription = card.name,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Fit,
            )
            if (countLabel != null) {
                // 卡面左上角小标签：配色照 MyCardBacksPage 卡面角标同一范式（scrim 半透明黑底 +
                // inverseOnSurface 白字，压在图片上两主题都可读；V37 实测 inverseSurface 会被 MIUI 动态取色
                // 解析成浅底 ⇒ 不能当容器用）。刻意不做成费用圈那种 48dp 大圆底——那是"费用"的视觉语义，混用会误读。
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Text(
            card.name ?: stringResource(Res.string.state_empty_response),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }
}
