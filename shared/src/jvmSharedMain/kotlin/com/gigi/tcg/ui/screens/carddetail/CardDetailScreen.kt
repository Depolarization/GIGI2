// 卡牌详情全屏页（v69）：
// ┌ 壳层 TopAppBar：标题「卡牌详情」+ 返回（GigiNavHost 提供，本页不自绘标题栏）
// ├ 有自巧：TabRow「标准 / 自行巧局」+ HorizontalPager 两页
// ├ 无自巧：不渲染 TabRow、不创建 Pager，下方锁定标准页
// └ 每页：CardFaceHeader（卡面 + 右下下载角标）→ 基础信息 → 技能 / 效果
//
// 卡面页已在 v69 删除；两页共用同一张标准卡面与同一个 coverDialog。
// 指示器：与 CardWikiRoute/WikiTabs、RankRoute、CardStatsRoute 完全同构 ——
// HorizontalPager + TabRow + TabRowDefaults.SecondaryIndicator，
// 用 currentPage + currentPageOffsetFraction 连续插值（拖动跟手），点击走 animateScrollToPage。
// 🔴 不要退回 offset{} 直接跳变（工程内孤例，已被用户实测否决）。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.cover_mode_no_info
import com.gigi.tcg.shared.generated.cover_section_effect
import com.gigi.tcg.shared.generated.cover_section_skills
import com.gigi.tcg.shared.generated.cover_skills_empty
import com.gigi.tcg.shared.generated.cover_tab_auto
import com.gigi.tcg.shared.generated.cover_tab_standard
import com.gigi.tcg.shared.generated.state_cover_loading
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.domain.CardDetail
import com.gigi.tcg.domain.CardSkill
import com.gigi.tcg.ui.components.CenteredScrollableContainer
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.components.ErrorState
import com.gigi.tcg.ui.components.LoadingView
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.PagerArrows
import kotlinx.coroutines.launch

@Composable
fun CardDetailScreen(
    container: GigiContainer,
    contentId: Long,
    modifier: Modifier = Modifier,
    /**
     * -1 = 读本次启动最后停留页（无记忆→标准）；
     * 0 = 强制标准（图鉴非自巧筛选）；
     * 1 = 优先自行巧局（图鉴自巧筛选，且该卡有自巧）。
     */
    initialPage: Int = -1,
) {
    val viewModel: CardDetailViewModel = viewModel(
        factory = CardDetailViewModel.factory(container, contentId),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val showToast = LocalToast.current

    var dialog by remember { mutableStateOf<DownloadDialogState?>(null) }
    var pendingDialog by remember { mutableStateOf<DownloadDialogState?>(null) }
    // 报告 §7.2「权限先行」：API < 29 在打开对话框之前申请，避免系统弹窗叠在应用对话框上。
    // P1-4c：申请逻辑收进 GigiPlatform（无需权限/已授权时立即回调 true），页面不再碰 Manifest。
    val requestStorage = LocalPlatform.current.rememberStoragePermissionRequest()
    val openDownload: (DownloadDialogState?) -> Unit = { target ->
        if (target != null) {
            pendingDialog = target
            requestStorage { granted ->
                if (granted) dialog = pendingDialog
                pendingDialog = null
            }
        }
    }

    val content = state as? CardDetailUiState.Content
    val detail = content?.detail
    // 同一张卡的标准卡面只构造一次；标准 / 自巧两页共用同一个对话框状态。
    // 头像选项仅角色牌传入；行动牌（事件牌）没有头像（VM 侧也不会解析）。
    val coverDialog = remember(detail?.info, content?.avatarUrl) {
        detail?.let { CardDownloads.coverDialog(it.info, avatarUrl = if (it.isAction) null else content?.avatarUrl) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        when (val current = state) {
            CardDetailUiState.Loading -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                CenteredScrollableContainer {
                    LoadingView(label = stringResource(Res.string.state_cover_loading))
                }
            }

            is CardDetailUiState.Error -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                ErrorState(
                    message = current.message,
                    onRetry = { viewModel.retry() },
                )
            }

            is CardDetailUiState.Content -> CardDetailContent(
                modifier = Modifier.weight(1f),
                detail = current.detail,
                initialPage = initialPage,
                coverDialog = coverDialog,
                onDownloadCover = { openDownload(coverDialog) },
                onDownloadIcon = { skill -> openDownload(CardDownloads.iconDialog(skill)) },
            )
        }
    }

    dialog?.let { current ->
        MediaDownloadDialog(
            state = current,
            saving = saving,
            onDismiss = { dialog = null },
            onSave = { option ->
                // 失败保持对话框打开（VM 只 toast 归因），成功才关闭
                viewModel.download(option, showToast) { dialog = null }
            },
        )
    }
}

@Composable
private fun CardDetailContent(
    detail: CardDetail,
    initialPage: Int,
    coverDialog: DownloadDialogState?,
    onDownloadCover: () -> Unit,
    onDownloadIcon: (CardSkill) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasAuto = detail.autoChess != null
    val standardListState = rememberLazyListState()
    val autoListState = rememberLazyListState()

    if (!hasAuto) {
        // 单页没有页选择；不写记忆，避免覆盖用户在其他卡上选过的标准/自巧页。
        ModePage(
            modifier = modifier,
            detail = detail,
            auto = false,
            listState = standardListState,
            coverDialog = coverDialog,
            onDownloadCover = onDownloadCover,
            onDownloadIcon = onDownloadIcon,
        )
        return
    }

    val pagerState = rememberPagerState(
        initialPage = resolveInitialPage(
            requested = initialPage,
            hasAuto = hasAuto,
            remembered = CardDetailTabMemory.lastPage,
        ),
        pageCount = { cardDetailPageCount(hasAuto) },
    )
    LaunchedEffect(pagerState.settledPage) {
        CardDetailTabMemory.remember(pagerState.settledPage)
    }
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        DetailTabs(
            pagerState = pagerState,
            titles = listOf(
                stringResource(Res.string.cover_tab_standard),
                stringResource(Res.string.cover_tab_auto),
            ),
            onTabClick = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
        )
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val auto = page == CARD_DETAIL_PAGE_AUTO
            ModePage(
                detail = detail,
                auto = auto,
                listState = if (auto) autoListState else standardListState,
                coverDialog = coverDialog,
                onDownloadCover = onDownloadCover,
                onDownloadIcon = onDownloadIcon,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ModePage(
    detail: CardDetail,
    auto: Boolean,
    listState: LazyListState,
    coverDialog: DownloadDialogState?,
    onDownloadCover: () -> Unit,
    onDownloadIcon: (CardSkill) -> Unit,
    modifier: Modifier = Modifier,
) {
    val action = detail.isAction
    val mode = detail.autoChess.takeIf { auto }
    // 行动牌基础信息只有一套；角色自巧第二套基础信息可能缺失（5 张）。
    val info = when {
        !auto -> detail.info
        action -> detail.info
        else -> mode?.info
    }
    val inheritedChips = if (auto && !action) identityChips(detail.info.attr.orEmpty()) else emptyList()
    val emptyHint = if (auto && !action && mode?.info == null) {
        stringResource(Res.string.cover_mode_no_info)
    } else {
        null
    }
    val skills = if (auto) mode?.skills.orEmpty() else detail.skills
    val effect = if (auto) mode?.effect else detail.effect

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
    ) {
        item(key = "face-$auto") {
            CardFaceHeader(
                info = detail.info,
                onDownload = if (coverDialog != null) onDownloadCover else null,
            )
        }
        item(key = "basic-$auto") {
            CardBasicInfoHeader(
                info = info,
                isAction = action,
                fallbackName = detail.info.name,
                extraChips = inheritedChips,
                emptyHint = emptyHint,
            )
        }
        item(key = "section-$auto") {
            CardSectionLabel(
                // 距信息卡 16dp、距首张卡 8dp（报告 §5.4）
                title = stringResource(
                    if (action) Res.string.cover_section_effect else Res.string.cover_section_skills,
                ),
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
        }
        when {
            action -> effect?.let { cardEffect ->
                item(key = "effect-$auto") {
                    CardEffectCard(effect = cardEffect, element = detail.element)
                }
            }

            skills.isEmpty() -> item(key = "empty-$auto") {
                EmptyState(title = stringResource(Res.string.cover_skills_empty))
            }

            else -> itemsIndexed(
                items = skills,
                key = { index, skill -> "skill-$auto-$index-${skill.name}" },
            ) { index, skill ->
                CardSkillCard(
                    skill = skill,
                    element = detail.element,
                    onDownloadIcon = onDownloadIcon,
                    // 卡片之间 12dp（最后一张不占）
                    modifier = Modifier.padding(bottom = if (index == skills.lastIndex) 0.dp else 12.dp),
                )
            }
        }
    }
}

/** 页签：指示器几何与动效与图鉴 / 排行 / 统计三处完全一致（报告 §6.1） */
@Composable
private fun DetailTabs(
    pagerState: PagerState,
    titles: List<String>,
    onTabClick: (Int) -> Unit,
) {
    val selectedTabIndex = pagerState.currentPage.coerceIn(0, (titles.size - 1).coerceAtLeast(0))
    // P2-6：右侧翻页箭头只在桌面出现，手机上 TabRow 仍铺满整行
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f)) {
    TabRow(
        selectedTabIndex = selectedTabIndex,
        indicator = { tabPositions ->
            if (tabPositions.isNotEmpty()) {
                val lastIndex = tabPositions.lastIndex
                // 连续页码 = 最近页 + 相对偏移；正向/反向拖动都跟手（同 WikiTabs / RankRoute V7G）
                val continuous = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, lastIndex.toFloat())
                val lo = continuous.toInt().coerceIn(0, lastIndex)
                val hi = (lo + 1).coerceAtMost(lastIndex)
                val t = (continuous - lo).coerceIn(0f, 1f)
                val from = tabPositions[lo]
                val to = tabPositions[hi]
                val leftDp: Dp = from.left + (to.left - from.left) * t
                val rightDp: Dp = from.right + (to.right - from.right) * t
                // 与官方 tabIndicatorOffset 同构：先 fillMaxWidth + wrapContentSize 解开固定宽度约束
                TabRowDefaults.SecondaryIndicator(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentSize(Alignment.BottomStart)
                        .offset(x = leftDp)
                        .width(rightDp - leftDp),
                )
            }
        },
    ) {
        titles.forEachIndexed { index, title ->
            Tab(
                selected = pagerState.currentPage == index,
                onClick = { onTabClick(index) },
                text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
        }
        PagerArrows(pagerState = pagerState, pageCount = titles.size)
    }
}
