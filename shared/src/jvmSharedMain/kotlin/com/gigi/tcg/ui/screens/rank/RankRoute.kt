// 积分排行榜页：移植 web/src/pages/RankPage.tsx（设计 §5.5）。
// 巅峰/赛事两 Tab（TabRow 指示器 + HorizontalPager 左右滑动）+ 分页 LazyColumn
// （首屏 60 条，滚到底自动追加）+ 刷新当前 Tab（桌面走右上角按钮；安卓可下拉，见 PullToRefreshHost，
// Loading/Error/Empty 三态同样可下拉）；
// 名次 = 下标 + 1，前三名是金/银/铜奖牌色；V39-H2 起**随主题取浅/深两档**（口径见 medalArgb 上方注释表），
// 第 1 名直接吃 LocalSemanticColors.gold（H 棒已按 Card/surface 双档验过），不再跨档引用 GoldColor 常量；
// 点击行回调 onOpenPlayerDetail(uid, avatarUrl)。
// V26：行点击把本行头像一并带出去——排行榜接口必定返回头像，而详情接口在无权访问
// （is_shield）时不给头像，弹窗靠这份入口头像兜底，避免退化成占位图标。

package com.gigi.tcg.ui.screens.rank

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_copy_uid
import com.gigi.tcg.shared.generated.rank_empty
import com.gigi.tcg.shared.generated.rank_search_hint
import com.gigi.tcg.shared.generated.rank_search_no_match
import com.gigi.tcg.shared.generated.rank_shown_count
import com.gigi.tcg.shared.generated.score_competition
import com.gigi.tcg.shared.generated.score_peak
import com.gigi.tcg.shared.generated.state_rank_loading
import com.gigi.tcg.shared.generated.toast_copied_uid
import org.jetbrains.compose.resources.stringResource
import com.gigi.tcg.data.model.RankInfo
import com.gigi.tcg.data.repo.RankTab
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.domain.search.RankHit
import com.gigi.tcg.domain.search.filterRankList
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.components.CenteredScrollableContainer
import com.gigi.tcg.ui.components.CompactSearchField
import com.gigi.tcg.ui.components.ContextMenuItem
import com.gigi.tcg.ui.components.DesktopContentFrame
import com.gigi.tcg.ui.components.DesktopContextMenuArea
import com.gigi.tcg.ui.components.DesktopRefreshAction
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.components.ErrorState
import com.gigi.tcg.ui.components.LoadingView
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.PagerArrows
import com.gigi.tcg.ui.components.PullToRefreshHost
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.theme.ContrastUtils
import com.gigi.tcg.ui.theme.LocalSemanticColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull

// 🔴 V39-H2 奖牌色（G2 审计清单③，仅白天不达标）：名次数字上屏在**页面底** `colorScheme.background`
// （夜 #141218 / 白 #FEF7FF，LazyColumn 无自有底），字号档 = titleMedium(16sp) 常规字重 ⇒ 按 WCAG 属
// **正文**，门槛 4.5（不是大字/图标档的 3.0）。
// 旧写法三处都翻车在同一条根因上：
//   ① 第 1 名直接 `import GoldColor`（暗色档鎏金）用在浅底 ⇒ 白天 2.14 ✗（跨档取色，没走 semantic.gold）。
//   ②③ 银/铜是**单值私有色**（不属于色板），单套定色不随主题 ⇒ 浅底要暗、深底要亮，
//      一套值数学上做不到（V39-G2 §4 的两区间不相交证明）。
// 改法与段位色同构：**色相/饱和锁死，只沿亮度轴做最小位移**，浅档新值直接取
// `.task/probe/tier_target_G2.py` 算出的保色相达标色（#697482 / #986940）。
// 对比度实测（[ContrastUtils.wcagContrast]，正文门槛 4.5；RankContrastTest 逐底钉死）：
// ```
//                                夜 × background #141218   白 × background #FEF7FF
//   第 1 名 semantic.gold        8.26  (#D4A643)           5.78  (#7B5E14)   ← 走主题槽，非本文件常量
//   第 2 名 深 #9AA2AD / 浅 #697482   7.21                     4.52  (旧单值 #9AA2AD 白天 2.45 ✗)
//   第 3 名 深 #B07A4A / 浅 #986940   5.07                     4.51  (旧单值 #B07A4A 白天 3.48 ✗)
// ```
/** 星银（深色档，V27 起的原值，夜 background 上 7.21） */
internal const val RANK_ARGB_SILVER = 0xFF9AA2AD.toInt()

/** 星银（亮色档，V39-H2 新增）：同色相/饱和压亮度，白 background 上 4.52 */
internal const val RANK_ARGB_SILVER_LIGHT = 0xFF697482.toInt()

/** 铜（深色档，原值，夜 background 上 5.07） */
internal const val RANK_ARGB_BRONZE = 0xFFB07A4A.toInt()

/** 铜（亮色档，V39-H2 新增）：白 background 上 4.51 */
internal const val RANK_ARGB_BRONZE_LIGHT = 0xFF986940.toInt()

/**
 * 名次 → 奖牌色 ARGB（第 2/3 名）；返回 null 表示不吃本表（第 1 名走 `semantic.gold`，
 * 第 4 名及以后走主题默认色）。纯函数、不依赖 Compose/Android，供 JVM 单测直接锁值与对比度。
 */
internal fun medalArgb(rank: Int, darkTheme: Boolean): Int? = when (rank) {
    2 -> if (darkTheme) RANK_ARGB_SILVER else RANK_ARGB_SILVER_LIGHT
    3 -> if (darkTheme) RANK_ARGB_BRONZE else RANK_ARGB_BRONZE_LIGHT
    else -> null
}

/**
 * 深浅两档判据照 `TierColors.kt` 的 `isDarkTierTheme()`：取 `colorScheme.background` 的相对亮度，
 * 不用 `isSystemInDarkTheme()`（深浅是 GigiTheme 的入参，只有色板本身才等于屏幕实际的底）。
 * 名次行就落在 background 上，所以这个判据同时就是「前景档」与「实际底」的同一件事。
 */
private fun ColorScheme.isDarkRankTheme(): Boolean =
    ContrastUtils.relativeLuminance(ContrastUtils.toArgb(background)) < 0.5

/** 名次奖牌色：第 1 名随主题吃 semantic.gold，第 2/3 名吃上面那两档，其余回落 onSurfaceVariant */
@Composable
private fun medalColor(rank: Int): Color {
    val colorScheme = MaterialTheme.colorScheme
    if (rank == 1) return LocalSemanticColors.current.gold
    return medalArgb(rank, colorScheme.isDarkRankTheme())?.let { Color(it) }
        ?: colorScheme.onSurfaceVariant
}

// V27 行内间距常量（用户在真机上要求：名次列贴左缘、收紧名次列自身留白、拉开头像与文字块）。
// 刻意用 const Int + `.dp`：JVM 单测（RankRowSpacingTest 对源码文本断言）能直接解析数值做区间校验。

/** 名次列左侧距列表左缘：16→8，让名次贴近左缘（≤8 且 ≥4，避免数字顶到屏幕边） */
private const val RANK_COLUMN_START_DP = 8

/**
 * 名次槽固定宽度：titleMedium（16sp）下 4 位数最宽 ≈ 16 × 0.6 × 4 = 38.4dp
 * （拉丁数字 advance ≈ 0.6×字号），取 40dp ⇒ 1~4 位数都不撑破、不换行不省略，
 * 且头像 x 位置跨行恒定（固定宽而非 wrapContent，杜绝随位数抖动）。
 */
private const val RANK_SLOT_WIDTH_DP = 40

/** 名次↔头像组间距：16→8，收窄空隙但仍 ≥4dp，名次数字与头像圆不粘连 */
private const val RANK_AVATAR_GAP_DP = 8

/** 头像→右侧信息列：12→16，头像与文字块是不同语义单元，拉开后层次更清晰 */
private const val AVATAR_INFO_GAP_DP = 16

/** 行上下内边距：8→10，去掉了「分数 · UID」并排的密集排布，行需要一点呼吸空间 */
private const val RANK_ROW_VERTICAL_DP = 10

/** 本人行底色透明度：`primary.copy(alpha)` 满宽铺底（口径同 Arco 2026-10-19 裁决：满宽、无圆角） */
private const val SELF_ROW_ALPHA = 0.12f

/**
 * 行间分隔线起点：与信息列（昵称/UID）左缘对齐 = 8 + 40 + 8 + 44 + 16 = 116dp。
 * 刻意算成常量而不是 measured offset：分隔线不需要跟随内容测量，固定值即可跨行稳定。
 */
private const val RANK_DIVIDER_INSET_DP = 116

/** 分隔线透明度：1dp 极细线，压到 0.6 才不会在深色底上抢视觉 */
private const val RANK_DIVIDER_ALPHA = 0.6f

/** 领奖台名次范围：前三名名次加粗（配色见 [medalColor]，银/铜走 [medalArgb] 两档） */
private const val PODIUM_COUNT = 3

private val rankTabs = listOf(RankTab.Peak, RankTab.Competition)

@Composable
private fun tabTitle(tab: RankTab): String =
    stringResource(if (tab == RankTab.Peak) Res.string.score_peak else Res.string.score_competition)

private fun uidOf(info: RankInfo): String = info.uid?.contentOrNull.orEmpty()

private fun rankListFor(state: RankUiState, tab: RankTab): AsyncRankList =
    if (tab == RankTab.Peak) state.peak else state.competition

/**
 * 回顶判定：query 与上一次记录值不同才需要回顶；相同（含从子页返回后重入组合）不滚动。
 * 纯函数便于 JVM 单测锁定「未变不 scroll / 变了才回顶」。
 */
internal fun queryChangedForScroll(previous: String, current: String): Boolean = previous != current

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankRoute(
    container: GigiContainer,
    onOpenPlayerDetail: (uid: String, avatarUrl: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: RankViewModel = viewModel(factory = RankViewModel.factory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val visibleCount by viewModel.visibleCount.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    // 两榜共享同一个搜索词（§4.2）：切 Tab 不清空；搜索态由 UI 层全量过滤，不发请求
    val query by viewModel.query.collectAsStateWithLifecycle()
    // 本人高亮靠「榜行 UID == 当前活跃账号 UID」：直接吃会话 UID（切账户/切服时随 key 重建刷新），
    // 不再额外请求任何接口 —— 榜单接口本身就有 uid，比较是纯本地动作。
    val selfUid by container.sessionUid.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(pageCount = { rankTabs.size })
    val scope = rememberCoroutineScope()

    // pager 落定页 → VM 单选切换；selectTab 内有 activeTab 幂等保护（同 tab 直接 return），
    // 且 VM 不回写 pager，单向数据流无回环。
    // ⚠️ 这里刻意用 settledPage（而非 currentPage）：数据加载只在滑动落定后触发，
    // 来回拖拽不反复请求；indicator 的实时跟随（下方 TabRow 用 currentPage）与它无关。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.selectTab(rankTabs[page])
        }
    }

    DesktopContentFrame(modifier = modifier) {
    Column(modifier = Modifier.fillMaxSize()) {
        // P2-6：Tab 行右侧是桌面专属的「翻页箭头 + 刷新按钮」；手机上两者都不渲染，TabRow 仍铺满整行
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
        TabRow(
            selectedTabIndex = pagerState.currentPage.coerceIn(0, rankTabs.lastIndex),
            indicator = { tabPositions ->
                val lastIndex = rankTabs.lastIndex
                // 连续页码 = 最近页 + 相对偏移（currentPageOffsetFraction ∈ [-0.5, 0.5]），
                // 用连续量插值 ⇒ 正向/反向滑动都跟手（V7G 修反向跳变：旧代码把负 fraction
                // coerceIn(0f, 1f) 夹成 0，反向拖动时 indicator 停在原 tab 直到翻页才跳）。
                val continuous = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, lastIndex.toFloat())
                val lo = continuous.toInt().coerceIn(0, lastIndex) // 非负 ⇒ toInt() 即 floor
                val hi = (lo + 1).coerceAtMost(lastIndex)
                val t = (continuous - lo).coerceIn(0f, 1f)
                val from = tabPositions[lo]
                val to = tabPositions[hi]
                val leftDp: Dp = from.left + (to.left - from.left) * t
                val rightDp: Dp = from.right + (to.right - from.right) * t
                // 必须与官方 tabIndicatorOffset 同构：先 fillMaxWidth + wrapContentSize(BottomStart)
                // 解开 TabRow 传给 indicator 的固定宽度约束（整行宽），否则显式宽度修饰符
                // 默认 enforceIncoming=true，被 constrainWidth 夹到整行宽
                // ⇒ indicator 横贯整个 TabRow（V7G 修的正是 V7A 的这个回归）。
                TabRowDefaults.SecondaryIndicator(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentSize(Alignment.BottomStart)
                        .offset { IntOffset(leftDp.roundToPx(), 0) }
                        .width(rightDp - leftDp),
                )
            },
        ) {
            rankTabs.forEachIndexed { index, tab ->
                Tab(
                    selected = pagerState.currentPage == index,
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                    text = { Text(tabTitle(tab)) },
                )
            }
        }
            }
            PagerArrows(pagerState = pagerState, pageCount = rankTabs.size)
            DesktopRefreshAction(refreshing = isRefreshing, onClick = viewModel::retry)
        }
        // 搜索框刻意挂在顶部 Row 与 PullToRefreshHost 之间，不进 RankPageContent：
        // 否则会随 Loading / Error / Empty 三态分支一起消失（§4.2）。两榜共用这一份 query。
        CompactSearchField(
            value = query,
            onValueChange = viewModel::setQuery,
            placeholder = stringResource(Res.string.rank_search_hint),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
        // 2026-12-16 第五轮：桌面端不挂下拉刷新手势（鼠标滚轮到顶继续滚会凭空吐一个圈）。
        // 刷新入口保留右上角的 DesktopRefreshAction；安卓仍可下拉。
        PullToRefreshHost(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::retry,
            modifier = Modifier.fillMaxSize(),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                RankPageContent(
                    tab = rankTabs[page],
                    list = rankListFor(state, rankTabs[page]),
                    query = query,
                    visibleCount = visibleCount,
                    selfUid = selfUid,
                    onRetry = viewModel::retry,
                    onLoadMore = viewModel::loadMore,
                    onOpenPlayerDetail = onOpenPlayerDetail,
                )
            }
        }
    }
    }
}

@Composable
private fun RankPageContent(
    tab: RankTab,
    list: AsyncRankList,
    query: String,
    visibleCount: Int,
    selfUid: String?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPlayerDetail: (uid: String, avatarUrl: String?) -> Unit,
) {
    when (list) {
        AsyncRankList.Loading, AsyncRankList.NotLoaded -> CenteredScrollableContainer {
            LoadingView(label = stringResource(Res.string.state_rank_loading))
        }

        is AsyncRankList.Error -> CenteredScrollableContainer {
            ErrorState(modifier = Modifier.fillMaxWidth(), message = list.message, onRetry = onRetry)
        }

        is AsyncRankList.Content -> {
            val searching = query.trim().isNotEmpty()
            // 搜索态一次全量过滤（不按 visibleCount 截断）；命中项携带原榜名次（RankHit.rank），
            // 行上屏名次取原榜名次，不用过滤后的序号重排。
            val filtered = remember(list.items, query) { filterRankList(list.items, query) }
            // 列表状态用 rememberSaveable + LazyListState.Saver 持久化：从玩家信息页返回时 composition 重建，
            // 滚动项与偏移不丢（VM 侧的 uiState / visibleCount / query 随 ViewModel 存活，已保留）。
            val listState by rememberSaveable(stateSaver = LazyListState.Saver) { mutableStateOf(LazyListState()) }
            // 仅在 query 真正变化时回顶：首次进入不触发；子页返回后 query 未变，绝不再 requestScrollToItem(0)
            // 把浏览位置拉回顶部（旧写法在 LaunchedEffect(query) 块内无条件回顶即本 bug 根因：
            // 重入组合就执行一次，与 query 是否变化无关）。
            var lastQuery by rememberSaveable { mutableStateOf(query) }
            LaunchedEffect(query) {
                if (queryChangedForScroll(lastQuery, query)) {
                    lastQuery = query
                    listState.requestScrollToItem(0)
                }
            }

            when {
                list.items.isEmpty() -> CenteredScrollableContainer {
                    EmptyState(
                        modifier = Modifier.fillMaxWidth(),
                        title = stringResource(Res.string.rank_empty, tabTitle(tab)),
                    )
                }

                searching && filtered.isEmpty() -> CenteredScrollableContainer {
                    // 独立空态：搜索无结果，区别于 rank_empty；复用共享 EmptyState 的图标 / 字号 / 间距排版
                    EmptyState(
                        modifier = Modifier.fillMaxWidth(),
                        title = stringResource(Res.string.rank_search_no_match),
                    )
                }

                else -> {
                    val shown = if (searching) {
                        filtered
                    } else {
                        remember(list.items, visibleCount) {
                            list.items.mapIndexed { index, info -> RankHit(info, index + 1) }
                                .take(visibleCount)
                        }
                    }
                    // 搜索态隐藏触底哨兵与计数行，loadMore 在 VM 层直接 return
                    val hasMore = !searching && shown.size < list.items.size
                    LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
                        itemsIndexed(shown, key = { _, hit -> "${uidOf(hit.info)}-${hit.rank}" }) { index, hit ->
                            RankRow(
                                info = hit.info,
                                rank = hit.rank,
                                tab = tab,
                                isSelf = selfUid != null && uidOf(hit.info) == selfUid,
                                isLast = index == shown.lastIndex && !hasMore,
                                onClick = { onOpenPlayerDetail(uidOf(hit.info), hit.info.avatarUrl) },
                            )
                        }
                        if (hasMore) {
                            item(key = "rank-sentinel") {
                                // 哨兵进入组合即触底：自动追加一页（对齐 IntersectionObserver 语义）
                                LaunchedEffect(Unit) { onLoadMore() }
                                Text(
                                    text = stringResource(Res.string.rank_shown_count, shown.size, list.items.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// 三态（Loading/Error/Empty）用共享 CenteredScrollableContainer：整屏居中且内部可滚动，
// 否则安卓端下拉刷新收不到 nestedScroll，这些状态下拉无反应（缺陷 B，见该组件 KDoc）。

/**
 * 榜单一行的材料（2026-12-16 六轮按用户拍板重排，与离屏稿 `RankRowPreviewProbeTest` 同形）：
 *
 * ```
 * 名次 | 头像 | 昵称                  2311   ← 积分独占行尾
 *             | UID
 * ```
 *
 * 🔴 **不显示段位**：巅峰榜/赛事榜只回 UID/昵称/头像/积分四个字段，段位要么靠天梯分本地换算
 * （榜分是巅峰分/赛事分，不是天梯分，推不出来），要么逐人再查一次主页（多一次请求）。
 * 用户已确认「能上榜的都是满段位」，段位图标与段位名在榜内没有信息量 —— 这也是不能照抄 Arco 行尾
 * 「段位名 + 徽章」那组的原因。
 * 🔴 **本人行**：`primary` 12% **满宽**底色（无圆角，口径同 Arco 2026-10-19 裁决：内缩圆角观感更差），
 * 昵称半粗、积分转主题色；不额外加「我」标签或左侧竖条（那只是噪音）。
 * 🔴 **行间分隔**：1dp 极细线，起点与信息列左缘对齐（[RANK_DIVIDER_INSET_DP]），末行与「加载更多」哨兵前都不画。
 */
@Composable
private fun RankRow(
    info: RankInfo,
    rank: Int,
    tab: RankTab,
    /** 该行 UID 是否等于当前活跃账号（决定满宽主题色底） */
    isSelf: Boolean,
    /** 是否为本页最后一行（最后一行不画分隔线，避免列表底部多一条悬空线） */
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rankColor = medalColor(rank)
    // 页头 Tab 已交代积分口径，行内只留数字：位置（行尾）+ 字重（SemiBold）承担「这是分数」的语义。
    val score = if (tab == RankTab.Peak) info.peakScore ?: 0 else info.score ?: 0
    val uid = uidOf(info)
    // V25：长按行直接复制该玩家 UID（与首页列表的长按语义一致）。
    val showToast = LocalToast.current
    // P1-4a：剪贴板从 Compose 的 LocalClipboardManager 换成平台入口 LocalPlatform
    // （Android=ClipboardManager、桌面=AWT），页面不再碰平台 API。
    val platform = LocalPlatform.current
    val copiedToast = stringResource(Res.string.toast_copied_uid, uid)
    // P2-6 桌面右键：与长按同一动作（复制 UID）；文案复用既有 action_copy_uid
    val copyLabel = stringResource(Res.string.action_copy_uid)
    val menu = remember(copyLabel, uid) {
        listOf(
            ContextMenuItem(
                label = copyLabel,
                onClick = {
                    platform.copyToClipboard(uid)
                    showToast(copiedToast)
                },
            ),
        )
    }
    val rowBody: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // drawBehind 在 padding 之前 ⇒ 底色吃满整行宽高（不随内边距缩进），与 Arco 的满宽口径一致
                .then(
                    if (isSelf) {
                        Modifier.drawBehind { drawRect(scheme.primary.copy(alpha = SELF_ROW_ALPHA)) }
                    } else {
                        Modifier
                    },
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        platform.copyToClipboard(uid)
                        showToast(copiedToast)
                    },
                )
                .padding(start = RANK_COLUMN_START_DP.dp, end = 16.dp)
                .padding(vertical = RANK_ROW_VERTICAL_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 名次列：固定 RANK_SLOT_WIDTH_DP 宽 + 居中 ⇒ 头像 x 位置跨行恒定、不随位数漂移；
            // 左右留白（行首 8dp、名次↔头像 8dp）均落在 4~8dp 区间：比旧版 16dp 收紧，
            // 名次更贴近左缘，又不与头像粘连（V27 用户要求）。
            // 刻意用显式 Spacer 而非 spacedBy：spacedBy 对所有子元素同间距，
            // 表达不了"名次↔头像 8dp（收紧密接）< 头像↔信息列 16dp（跨语义组拉开）"的层次。
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (rank <= PODIUM_COUNT) FontWeight.Bold else FontWeight.Normal,
                color = rankColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(RANK_SLOT_WIDTH_DP.dp),
            )
            Spacer(Modifier.width(RANK_AVATAR_GAP_DP.dp))
            Avatar(url = info.avatarUrl, size = 44.dp, contentDescription = info.nickname)
            Column(modifier = Modifier.weight(1f).padding(start = AVATAR_INFO_GAP_DP.dp)) {
                Text(
                    text = info.nickname.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelf) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = uid,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 行尾：积分独占。不再和 UID 挤成「分数 · UID」两段拼接（旧版信息密度过高、扫榜要在两个语义间跳）。
            // 2026-12-16 七轮：积分用等宽字体（同卡牌统计数值列），四位数字等宽对齐，跨行更好逐位比对。
            Text(
                text = "$score",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.SemiBold,
                color = if (isSelf) scheme.primary else scheme.onSurface,
                maxLines = 1,
            )
        }
    }
    val withDivider: @Composable () -> Unit = {
        Column {
            rowBody()
            if (!isLast) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = RANK_DIVIDER_INSET_DP.dp, end = 16.dp),
                    thickness = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = RANK_DIVIDER_ALPHA),
                )
            }
        }
    }
    DesktopContextMenuArea(items = menu) { withDivider() }
}
