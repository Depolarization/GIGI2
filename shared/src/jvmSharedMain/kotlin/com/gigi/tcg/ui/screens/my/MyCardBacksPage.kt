// 卡背图鉴（设计 §3.3）：gcg/cardBackList 网格，未收集置灰 + 角标。
// 🔴 接口返回的是**全部**卡背（实测 28 张 = 25 已得 / 3 未得），没有「只回已收集」的开关参数 ⇒
// 「图鉴」口径靠 has_obtained 自己标灰；顶部计数分母就是列表长度（全部卡背）。
// 图优先 image_v2（28/28 全有），image 只有 21/28 有 ⇒ 仅在 image_v2 缺失时回落。
// V38-D：卡背可点开下载弹层（与卡牌图鉴同一套 ModalBottomSheet 体验）。弹层状态**留在页内**
// （不是像卡面那样提升到 NavHost 的路由参数）：卡面需要它是因为「点任意列表项 ⇒ 全局拉 wiki 详情」，
// 而卡背的下载数据就在本行 item 里，页内持有少一个跨文件状态、也避开动 GigiNavHost 的导航段。
// 2026-11-18 用户拍板：未收集的卡背也可点开查看大图；2026-12-10 起未收集也可直接下载原图。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.di.GigiContainer

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.my_cardback_count
import com.gigi.tcg.shared.generated.my_cardback_locked
import com.gigi.tcg.shared.generated.my_empty_cardbacks
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.data.model.GcgCardBack
import com.gigi.tcg.shared.generated.action_view
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.components.ContextMenuItem
import com.gigi.tcg.ui.components.DesktopContextMenuArea
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.dialogs.cardback.CardBackDownloadSheet
import com.gigi.tcg.ui.dialogs.cardback.resolveCardBackImageUrl
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp

private const val CARD_BACK_ASPECT_RATIO: Float = 160f / 275f

/** 未收集置灰：只压图，角标保持实色，否则「未收集」三个字会跟着一起淡掉 */
private const val LOCKED_ALPHA = 0.35f

/**
 * 自适应列数：手机档（<840dp）按最小格宽塞最多列——可用宽 328dp（360 − 左右 16dp×2）、间距 8dp 时
 * `(328 + 8) / (100 + 8) = 3`，仍是 3 列；桌面档（≥840dp）按 [DESKTOP_CARD_MAX_WIDTH_DP] 上限求列，
 * 宽窗增列而不把卡背拉大（S4 六屏口径，卡背同样不许被拉伸）。
 */
private const val CARDBACK_MIN_ITEM_WIDTH_DP = 100f
private const val CARDBACK_MAX_COLUMNS = 16

/** 原值照搬：网格内容内边距 16dp、格间距 8dp（Android 观感一个像素都不动） */
private val CARDBACK_GRID_PADDING = 16.dp
private val CARDBACK_GRID_SPACING = 8.dp

private val CardBackShape = RoundedCornerShape(8.dp)

@Composable
fun MyCardBacksPage(container: GigiContainer, modifier: Modifier = Modifier) {
    val viewModel: MyViewModel = viewModel(factory = MyViewModel.factory(container))
    val activeUid by viewModel.activeUid.collectAsStateWithLifecycle()
    val cardBackData by viewModel.cardBackList.collectAsStateWithLifecycle()

    // 装载幂等：同账户重入不清空（VM 只在 uid 变化时清空），命中内存缓存后静默替换 ⇒ 网格不闪。
    LaunchedEffect(activeUid) { viewModel.loadCardBackList() }

    val cardBacks = cardBackData?.cardBackList.orEmpty()
    // 下载弹层的目标卡背：持有整条 item（直链/id 都在里面），关弹层即复位
    var sheetCardBack by remember { mutableStateOf<GcgCardBack?>(null) }

    MySubpageScaffold(modifier = modifier) {
        if (cardBacks.isEmpty()) {
            // 空态居中：StateViews 的 EmptyState 只管横向居中、不接管剩余空间（且它把
            // fillMaxWidth() 写在传入 modifier 之后），所以在调用点用 weight(1f) + Box 居中包住它。
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(title = stringResource(Res.string.my_empty_cardbacks))
            }
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        Res.string.my_cardback_count,
                        cardBacks.count { it.hasObtained == true },
                        cardBacks.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                // S4：列数按实测宽自适应 —— 360dp 手机仍是 3 列；桌面宽窗按 160dp 上限增列（上限 16）。
                // 🔴 LazyVerticalGrid(Fixed(n)) 给 item 的约束是 min=max=格子宽，item 上的 widthIn 会被顶回去
                // ⇒ 上限靠「缩容器」落地：网格夹到 n·cell+(n-1)·gap+2·padding 再居中，格子天然 ≤160dp。
                // weight(1f) 必须留在 BoxWithConstraints 上：它才是「计数行之后的剩余高度」的持有者。
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    val innerWidthDp = maxWidth.value - CARDBACK_GRID_PADDING.value * 2
                    val columns = cardColumns(
                        availableWidthDp = innerWidthDp,
                        minItemWidthDp = CARDBACK_MIN_ITEM_WIDTH_DP,
                        maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                        gapDp = CARDBACK_GRID_SPACING.value,
                        maxColumns = CARDBACK_MAX_COLUMNS,
                    )
                    val cellDp = cardItemWidthDp(
                        availableWidthDp = innerWidthDp,
                        columns = columns,
                        minItemWidthDp = CARDBACK_MIN_ITEM_WIDTH_DP,
                        maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                        gapDp = CARDBACK_GRID_SPACING.value,
                    )
                    val gridMaxDp = columns * cellDp + (columns - 1) * CARDBACK_GRID_SPACING.value +
                        CARDBACK_GRID_PADDING.value * 2
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier.widthIn(max = gridMaxDp.dp).fillMaxSize(),
                            contentPadding = PaddingValues(CARDBACK_GRID_PADDING),
                            horizontalArrangement = Arrangement.spacedBy(CARDBACK_GRID_SPACING),
                            verticalArrangement = Arrangement.spacedBy(CARDBACK_GRID_SPACING),
                        ) {
                            itemsIndexed(
                                cardBacks,
                                key = { index, item -> stableItemKey(item.id, index) },
                            ) { _, item ->
                                CardBackTile(cardBack = item, onClick = { sheetCardBack = item })
                            }
                        }
                    }
                }
            }
        }
    }

    CardBackDownloadSheet(container = container, cardBack = sheetCardBack, onDismiss = { sheetCardBack = null })
}

@Composable
private fun CardBackTile(cardBack: GcgCardBack, onClick: () -> Unit) {
    val obtained = cardBack.hasObtained == true
    val canOpen = resolveCardBackImageUrl(cardBack) != null
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    // P2-6 桌面右键：「查看」复用点击的同一回调（打开下载弹层），不新写业务；Android 侧 actual 直接放行
    val viewLabel = stringResource(Res.string.action_view)
    val menuItems = remember(canOpen, viewLabel) {
        listOf(ContextMenuItem(label = viewLabel, enabled = canOpen, onClick = onClick))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        DesktopContextMenuArea(items = menuItems) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CARD_BACK_ASPECT_RATIO)
                    .clip(CardBackShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .then(
                        if (hovered && canOpen) {
                            Modifier.border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                shape = CardBackShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .hoverable(hoverSource, enabled = canOpen)
                    // 未收集的卡背也可点开查看大图并下载原图：
                    // 🔴 只有「两个图字段都空、连预览都拿不到」时才不可点。
                    .clickable(enabled = canOpen, onClick = onClick),
            ) {
                AppImage(
                    // 与下载弹层同一个取图判据（image_v2 优先、缺失回落 image）⇒ 看到的就是能下下来的那张
                    model = resolveCardBackImageUrl(cardBack),
                    // 卡背接口没有名字字段（只有 id），装饰性内容不给读屏播报
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (obtained) 1f else LOCKED_ALPHA),
                    contentScale = ContentScale.Fit,
                )
                if (!obtained) {
                    Text(
                        stringResource(Res.string.my_cardback_locked),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
            }
        }
    }
}
