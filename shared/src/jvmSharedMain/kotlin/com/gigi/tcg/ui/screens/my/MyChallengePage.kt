// 胜冠之试（V72 重做）：主面板 = 连胜摘要 → 参赛卡组横轨 → 荣誉网格 / 选中详情。
// 页面主体固定占满「容器高 − dock peek」并内部自滚；底部 BottomSheetScaffold 是常驻的旬列表 dock。
// 日期区间不再进主面板（旬名由 dock 的 peek 标题承担）；Sheet 行只给「N 连胜 / 0 胜 / 未参赛」。
//
// 🔴 为什么不预取 9 旬整份 record：私有接口有保流窗口。Sheet 展开时先预取选中旬 + 可视前 3 行，
// 每个被组合到的行再各自补一次，并发上限 2，结果写独立的 challengeWinCounts；
// 用户点某行时才走 loadChallengeRecord。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.di.GigiContainer

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.my_challenge_deck_meta
import com.gigi.tcg.shared.generated.my_challenge_deck_rail_meta
import com.gigi.tcg.shared.generated.my_challenge_deck_rail_title
import com.gigi.tcg.shared.generated.my_challenge_deck_view
import com.gigi.tcg.shared.generated.my_challenge_deck_win_pill
import com.gigi.tcg.shared.generated.my_challenge_detail_honor_sub
import com.gigi.tcg.shared.generated.my_challenge_detail_link
import com.gigi.tcg.shared.generated.my_challenge_entry
import com.gigi.tcg.shared.generated.my_challenge_honor_collapse
import com.gigi.tcg.shared.generated.my_challenge_honor_crown
import com.gigi.tcg.shared.generated.my_challenge_honor_crown_unit
import com.gigi.tcg.shared.generated.my_challenge_honor_damage
import com.gigi.tcg.shared.generated.my_challenge_honor_expand
import com.gigi.tcg.shared.generated.my_challenge_honor_hurt
import com.gigi.tcg.shared.generated.my_challenge_honor_kill
import com.gigi.tcg.shared.generated.my_challenge_honor_kill_unit
import com.gigi.tcg.shared.generated.my_challenge_honor_max_damage
import com.gigi.tcg.shared.generated.my_challenge_honor_meta
import com.gigi.tcg.shared.generated.my_challenge_honor_point_unit
import com.gigi.tcg.shared.generated.my_challenge_honor_title
import com.gigi.tcg.shared.generated.my_challenge_next_period
import com.gigi.tcg.shared.generated.my_challenge_not_joined
import com.gigi.tcg.shared.generated.my_challenge_prev_period
import com.gigi.tcg.shared.generated.my_challenge_streak
import com.gigi.tcg.shared.generated.my_challenge_streak_unit
import com.gigi.tcg.shared.generated.my_challenge_summary_period
import com.gigi.tcg.shared.generated.my_challenge_win_unit
import com.gigi.tcg.shared.generated.my_challenge_zero_win
import com.gigi.tcg.shared.generated.my_deck_entry
import com.gigi.tcg.shared.generated.my_empty_challenges
import com.gigi.tcg.shared.generated.state_empty_response
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.data.model.GcgChallengeDeck
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.data.model.GcgHonorCharacter
import com.gigi.tcg.data.model.GcgSchedule
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.components.CARD_FACE_ASPECT_RATIO
import com.gigi.tcg.ui.components.DeckCardShape
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.theme.LocalSemanticColors

// ───────────────────────── dock 尺寸（M3 实装常量推导，非拍脑袋） ─────────────────────────
internal const val DOCK_HANDLE_HEIGHT_DP: Float = 48f
internal const val DOCK_TITLE_BAR_HEIGHT_DP: Float = 48f
internal const val DOCK_EXPANDED_HEIGHT_FRACTION: Float = 0.6f

/** 荣誉格：最大列数 / 最小格宽 / 间距；桌面宽窗卡面夹到 [DESKTOP_CARD_MAX_WIDTH_DP]，整组居中 */
private const val HONOR_MAX_COLUMNS = 3
private const val HONOR_MIN_ITEM_WIDTH_DP = 100f
private val HONOR_GAP = 8.dp

internal fun dockPeekHeightDp(): Dp = (DOCK_HANDLE_HEIGHT_DP + DOCK_TITLE_BAR_HEIGHT_DP).dp

internal fun dockExpandedContentHeightDp(containerHeightDp: Float): Dp =
    (containerHeightDp * DOCK_EXPANDED_HEIGHT_FRACTION - DOCK_HANDLE_HEIGHT_DP)
        .coerceAtLeast(DOCK_TITLE_BAR_HEIGHT_DP)
        .dp

// ───────────────────────── 旬选中/翻页（纯函数，JVM 单测钉死） ─────────────────────────
internal fun clampScheduleIndex(index: Int?, count: Int): Int? =
    if (count <= 0) null else index?.coerceIn(0, count - 1) ?: 0

internal fun canGoPreviousSchedule(index: Int, count: Int): Boolean =
    count > 0 && index in 0 until count - 1

internal fun canGoNextSchedule(index: Int, count: Int): Boolean =
    count > 0 && index > 0

internal fun previousScheduleIndex(index: Int, count: Int): Int? =
    if (canGoPreviousSchedule(index, count)) index + 1 else null

internal fun nextScheduleIndex(index: Int, count: Int): Int? =
    if (canGoNextSchedule(index, count)) index - 1 else null

internal fun scheduleTitleAt(index: Int, schedules: List<GcgSchedule>, fallback: String): String =
    schedules.getOrNull(index)?.name?.takeIf { it.isNotBlank() } ?: fallback


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyChallengePage(
    container: GigiContainer,
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenDeck: (Int, Int, String) -> Unit = { _, _, _ -> },
) {
    val viewModel: MyViewModel = viewModel(factory = MyViewModel.factory(container))
    val activeUid by viewModel.activeUid.collectAsStateWithLifecycle()
    val scheduleData by viewModel.challengeSchedule.collectAsStateWithLifecycle()
    val recordData by viewModel.challengeRecord.collectAsStateWithLifecycle()
    val winCounts by viewModel.challengeWinCounts.collectAsStateWithLifecycle()
    val pendingCardContentId by viewModel.pendingCardContentId.collectAsStateWithLifecycle()
    val entryTitle = stringResource(Res.string.my_challenge_entry)

    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastUid by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(activeUid) {
        val uid = activeUid
        if (uid != null && uid != lastUid) selectedIndex = null
        if (uid != null) lastUid = uid
        viewModel.loadChallengeSchedule()
        viewModel.loadWikiCardIndex()
    }
    LaunchedEffect(pendingCardContentId) {
        pendingCardContentId?.let { contentId ->
            onOpenCard(contentId)
            viewModel.consumePendingCard()
        }
    }

    val schedules = scheduleData?.scheduleList.orEmpty()
    val selected = clampScheduleIndex(selectedIndex, schedules.size)
    val selectedSchedule = selected?.let { schedules[it] }
    val desktop = LocalPlatform.current.isDesktop
    val dockState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(),
    )
    val sheetExpanded = dockState.bottomSheetState.currentValue == SheetValue.Expanded

    val scheduleId = selectedSchedule?.id
    LaunchedEffect(scheduleId) { scheduleId?.let { viewModel.loadChallengeRecord(it) } }
    LaunchedEffect(desktop, sheetExpanded, selected, schedules) {
        // 桌面左栏常驻，可见旬直接预取；手机仍只在 dock 展开时预取。
        if (!desktop && !sheetExpanded) return@LaunchedEffect
        val ids = challengePrefetchScheduleIds(selected ?: 0, schedules)
        if (ids.isNotEmpty()) viewModel.loadChallengeWinCounts(ids)
    }

    if (selected == null || selectedSchedule == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(title = stringResource(Res.string.my_empty_challenges))
        }
        return
    }

    val selectedSummary = recordData?.let(::challengeWinSummaryOf)

    if (desktop) {
        // 桌面：左侧旬列表常驻，右侧主内容随选中旬切换；不再用底部 sheet 盖住战绩。
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val railWidth = challengeRailWidthDp(maxWidth.value)
            Row(modifier = Modifier.fillMaxSize()) {
                ChallengeRail(
                    schedules = schedules,
                    selectedIndex = selected,
                    entryTitle = entryTitle,
                    winCounts = winCounts,
                    selectedSummary = selectedSummary,
                    prefetchEnabled = true,
                    onRequestWinCount = { id -> viewModel.loadChallengeWinCounts(listOf(id)) },
                    onSelect = { selectedIndex = it },
                    onPrevious = { previousScheduleIndex(selected, schedules.size)?.let { selectedIndex = it } },
                    onNext = { nextScheduleIndex(selected, schedules.size)?.let { selectedIndex = it } },
                    modifier = Modifier
                        .width(railWidth)
                        .fillMaxHeight(),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    ChallengeBody(
                        schedule = selectedSchedule,
                        record = recordData,
                        onOpenCardName = viewModel::requestOpenCard,
                        onOpenDeck = { deckIndex ->
                            scheduleId?.let { onOpenDeck(it, deckIndex, selectedSchedule.name.orEmpty()) }
                        },
                        // 右侧内容顶部留 16dp：Hero 是圆角卡面，贴到窗口顶边会被切掉圆角；
                        // 左栏旬列表标题行自带 8dp，右栏取工程内页内距 16dp 作基准。
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 16.dp),
                    )
                }
            }
        }
    } else {
        androidx.compose.material3.BottomSheetScaffold(
            modifier = modifier,
            scaffoldState = dockState,
            sheetPeekHeight = dockPeekHeightDp(),
            containerColor = Color.Transparent,
            sheetContent = {
                ChallengeDock(
                    schedules = schedules,
                    selectedIndex = selected,
                    entryTitle = entryTitle,
                    winCounts = winCounts,
                    selectedSummary = selectedSummary,
                    prefetchEnabled = sheetExpanded,
                    onRequestWinCount = { id -> viewModel.loadChallengeWinCounts(listOf(id)) },
                    onSelect = { selectedIndex = it },
                    onPrevious = { previousScheduleIndex(selected, schedules.size)?.let { selectedIndex = it } },
                    onNext = { nextScheduleIndex(selected, schedules.size)?.let { selectedIndex = it } },
                )
            },
            content = { bodyPadding ->
                ChallengeBody(
                    schedule = selectedSchedule,
                    record = recordData,
                    onOpenCardName = viewModel::requestOpenCard,
                    onOpenDeck = { deckIndex ->
                        scheduleId?.let { onOpenDeck(it, deckIndex, selectedSchedule.name.orEmpty()) }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bodyPadding)
                        // 2026-12-16 七轮：M3 的 bodyPadding 只含 dock peek 的 bottom、top 恒为 0，
                        // 真机实测 Hero 卡直接贴在 TabRow 下沿（0dp 接顶）。与桌面右栏/收藏对局同取 16dp。
                        .padding(top = 16.dp),
                )
            },
        )
    }
}

/** 桌面左侧旬栏宽：约 24% 可用宽，夹在 240–300dp；极窄窗口最多占 40%，给右侧战绩留主空间。 */
internal fun challengeRailWidthDp(availableWidthDp: Float): Dp {
    val preferred = (availableWidthDp * 0.24f).coerceIn(240f, 300f)
    return preferred.coerceAtMost((availableWidthDp * 0.4f).coerceAtLeast(0f)).dp
}

@Composable
private fun ChallengeDock(
    schedules: List<GcgSchedule>,
    selectedIndex: Int,
    entryTitle: String,
    winCounts: Map<Int, ChallengeWinSummary>,
    selectedSummary: ChallengeWinSummary?,
    prefetchEnabled: Boolean,
    onRequestWinCount: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(dockExpandedContentHeightDp(maxHeight.value)),
        ) {
            DockTitleBar(
                title = scheduleTitleAt(selectedIndex, schedules, entryTitle),
                canGoPrevious = canGoPreviousSchedule(selectedIndex, schedules.size),
                canGoNext = canGoNextSchedule(selectedIndex, schedules.size),
                onPrevious = onPrevious,
                onNext = onNext,
            )
            ChallengeScheduleList(
                schedules = schedules,
                selectedIndex = selectedIndex,
                winCounts = winCounts,
                selectedSummary = selectedSummary,
                prefetchEnabled = prefetchEnabled,
                onRequestWinCount = onRequestWinCount,
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 桌面左侧常驻旬列表：标题行 + 可滚动旬行；选中行只改右侧内容，不再动任何 sheet 档位。 */
@Composable
private fun ChallengeRail(
    schedules: List<GcgSchedule>,
    selectedIndex: Int,
    entryTitle: String,
    winCounts: Map<Int, ChallengeWinSummary>,
    selectedSummary: ChallengeWinSummary?,
    prefetchEnabled: Boolean,
    onRequestWinCount: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            DockTitleBar(
                title = scheduleTitleAt(selectedIndex, schedules, entryTitle),
                canGoPrevious = canGoPreviousSchedule(selectedIndex, schedules.size),
                canGoNext = canGoNextSchedule(selectedIndex, schedules.size),
                onPrevious = onPrevious,
                onNext = onNext,
            )
            ChallengeScheduleList(
                schedules = schedules,
                selectedIndex = selectedIndex,
                winCounts = winCounts,
                selectedSummary = selectedSummary,
                prefetchEnabled = prefetchEnabled,
                onRequestWinCount = onRequestWinCount,
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

@Composable
private fun ChallengeScheduleList(
    schedules: List<GcgSchedule>,
    selectedIndex: Int,
    winCounts: Map<Int, ChallengeWinSummary>,
    selectedSummary: ChallengeWinSummary?,
    prefetchEnabled: Boolean,
    onRequestWinCount: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(schedules, key = { index, item -> stableItemKey(item.id, index) }) { index, item ->
            val summary = if (index == selectedIndex) {
                selectedSummary ?: item.id?.let(winCounts::get)
            } else {
                item.id?.let(winCounts::get)
            }
            LaunchedEffect(prefetchEnabled, item.id) {
                if (prefetchEnabled) item.id?.let(onRequestWinCount)
            }
            ScheduleRow(
                schedule = item,
                selected = index == selectedIndex,
                summary = summary,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun DockTitleBar(
    title: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_TITLE_BAR_HEIGHT_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious, enabled = canGoPrevious) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(Res.string.my_challenge_prev_period),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNext, enabled = canGoNext) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(Res.string.my_challenge_next_period),
            )
        }
    }
}

@Composable
private fun ChallengeBody(
    schedule: GcgSchedule,
    record: GcgChallengeRecordData?,
    onOpenCardName: (String?) -> Unit,
    onOpenDeck: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val scheduleId = schedule.id
    LaunchedEffect(scheduleId) { scrollState.scrollTo(0) }

    val summary = record?.let(::challengeWinSummaryOf)
    val decks = record?.deckList.orEmpty()
    // 报告口径：按胜场降序，5 胜卡组置顶；保留原始下标给只读路由取 deck_list[index]。
    val deckEntries = remember(decks) {
        decks.withIndex().sortedByDescending { challengeDeckWinCount(it.value) }
    }
    val honors = record?.honorCharacter.orEmpty()
    val hasData = summary?.participated == true

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState),
    ) {
        if (summary != null) {
            ChallengeSummaryHero(
                scheduleName = schedule.name.orEmpty(),
                summary = summary,
                modifier = Modifier.padding(horizontal = MyRowHorizontalPadding),
            )
        }

        if (record == null) {
            // 回包前保持静默，沿用 V36 口径；不画「加载中」占位避免切旬闪烁
        } else if (hasData) {
            if (decks.isNotEmpty()) {
                SectionHead(
                    title = stringResource(Res.string.my_challenge_deck_rail_title),
                    meta = stringResource(Res.string.my_challenge_deck_rail_meta, decks.size),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = MyRowHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        items = deckEntries,
                        key = { _, entry -> entry.index },
                    ) { _, entry ->
                        ChallengeDeckCard(
                            entry = entry.value,
                            onClick = { onOpenDeck(entry.index) },
                        )
                    }
                }
            }

            if (honors.isNotEmpty()) {
                HonorSection(
                    scheduleId = schedule.id ?: -1,
                    honors = honors,
                    onOpenCardName = onOpenCardName,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ChallengeSummaryHero(
    scheduleName: String,
    summary: ChallengeWinSummary,
    modifier: Modifier = Modifier,
) {
    val outcome = summary.outcome

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.my_challenge_summary_period),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    when (outcome) {
                        is ChallengeOutcome.Wins -> {
                            Text(
                                text = outcome.count.toString(),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(Res.string.my_challenge_streak_unit),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp, bottom = 3.dp),
                            )
                        }
                        ChallengeOutcome.ZeroWins -> {
                            Text(
                                text = "0",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(Res.string.my_challenge_win_unit),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp, bottom = 3.dp),
                            )
                        }
                        ChallengeOutcome.NotJoined -> Text(
                            text = stringResource(Res.string.my_challenge_not_joined),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (scheduleName.isNotBlank()) {
                Text(
                    text = scheduleName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionHead(title: String, meta: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = MyRowHorizontalPadding, end = MyRowHorizontalPadding, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (meta != null) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChallengeDeckCard(entry: GcgChallengeDeck, onClick: () -> Unit) {
    val avatars = entry.deck?.avatarCards.orEmpty()
    val winCount = challengeDeckWinCount(entry)
    Card(
        onClick = onClick,
        modifier = Modifier.widthIn(max = 320.dp).width(232.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = if (winCount >= 5) {
            BorderStroke(1.dp, LocalSemanticColors.current.gold)
        } else {
            null
        },
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                avatars.forEach { card ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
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
                repeat((3 - avatars.size).coerceAtLeast(0)) {
                    Spacer(Modifier.weight(1f))
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = challengeDeckName(entry.deck, stringResource(Res.string.my_deck_entry)),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                WinPill(winCount)
            }
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        Res.string.my_challenge_deck_meta,
                        challengeDeckActionKinds(entry.deck),
                        challengeDeckActionCount(entry.deck),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(Res.string.my_challenge_deck_view),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun WinPill(winCount: Int) {
    val container = if (winCount > 0) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val content = if (winCount > 0) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = stringResource(Res.string.my_challenge_deck_win_pill, winCount),
        style = MaterialTheme.typography.labelSmall,
        color = content,
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
private fun HonorSection(
    scheduleId: Int,
    honors: List<GcgHonorCharacter>,
    onOpenCardName: (String?) -> Unit,
) {
    var expanded by rememberSaveable(scheduleId) { mutableStateOf(false) }
    var selectedIndex by rememberSaveable(scheduleId) { mutableStateOf(0) }
    val selectedSafe = selectedIndex.coerceIn(0, (honors.size - 1).coerceAtLeast(0))
    val visible = if (expanded) honors else honors.take(3)

    SectionHead(
        title = stringResource(Res.string.my_challenge_honor_title),
        meta = stringResource(Res.string.my_challenge_honor_meta),
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MyRowHorizontalPadding),
    ) {
        val columns = cardColumns(
            availableWidthDp = maxWidth.value,
            minItemWidthDp = HONOR_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
            gapDp = HONOR_GAP.value,
            maxColumns = HONOR_MAX_COLUMNS,
        )
        val perItemDp = cardItemWidthDp(
            availableWidthDp = maxWidth.value,
            columns = columns,
            minItemWidthDp = HONOR_MIN_ITEM_WIDTH_DP,
            maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
            gapDp = HONOR_GAP.value,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(HONOR_GAP),
        ) {
            visible.chunked(columns).forEachIndexed { rowIndex, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HONOR_GAP, Alignment.CenterHorizontally),
                ) {
                    row.forEachIndexed { columnIndex, honor ->
                        val index = rowIndex * columns + columnIndex
                        HonorTile(
                            honor = honor,
                            selected = index == selectedSafe,
                            onClick = { selectedIndex = index },
                            modifier = Modifier.width(perItemDp.dp),
                        )
                    }
                }
            }
            if (honors.size > 3) {
                FilledTonalButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (expanded) {
                            stringResource(Res.string.my_challenge_honor_collapse)
                        } else {
                            stringResource(Res.string.my_challenge_honor_expand, honors.size)
                        },
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                    )
                }
            }
            HonorDetail(
                honor = honors.getOrNull(selectedSafe),
                index = selectedSafe,
                onClick = { onOpenCardName(honors.getOrNull(selectedSafe)?.name) },
            )
        }
    }
}

@Composable
private fun HonorTile(
    honor: GcgHonorCharacter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = honor.name?.trim()?.takeIf { it.isNotEmpty() }
    Card(
        modifier = modifier
            .offset(y = if (selected) (-1).dp else 0.dp)
            .clickable(
                onClickLabel = stringResource(Res.string.my_challenge_detail_link),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = if (selected) {
            BorderStroke(1.dp, LocalSemanticColors.current.gold)
        } else {
            null
        },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CARD_FACE_ASPECT_RATIO)
                    .clip(DeckCardShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AppImage(
                    model = honor.cardFace?.takeIf { it.isNotBlank() }
                        ?: honor.cardIcon?.takeIf { it.isNotBlank() },
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    text = "✦ ${honor.hornorCnt ?: 0}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            Text(
                text = name ?: stringResource(Res.string.state_empty_response),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun HonorDetail(
    honor: GcgHonorCharacter?,
    index: Int,
    onClick: () -> Unit,
) {
    if (honor == null) return
    val name = honor.name?.trim()?.takeIf { it.isNotEmpty() }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(Res.string.my_challenge_detail_link),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .aspectRatio(CARD_FACE_ASPECT_RATIO)
                    .clip(DeckCardShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AppImage(
                    model = honor.cardFace?.takeIf { it.isNotBlank() }
                        ?: honor.cardIcon?.takeIf { it.isNotBlank() },
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = name ?: stringResource(Res.string.state_empty_response),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                Res.string.my_challenge_detail_honor_sub,
                                honor.hornorCnt ?: 0,
                                index + 1,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.my_challenge_detail_link),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    HonorStat(
                        label = stringResource(Res.string.my_challenge_honor_kill),
                        value = honor.killCnt,
                        unit = stringResource(Res.string.my_challenge_honor_kill_unit),
                        modifier = Modifier.weight(1f),
                    )
                    HonorStat(
                        label = stringResource(Res.string.my_challenge_honor_max_damage),
                        value = honor.maxDamage,
                        unit = stringResource(Res.string.my_challenge_honor_point_unit),
                        modifier = Modifier.weight(1f),
                    )
                    HonorStat(
                        label = stringResource(Res.string.my_challenge_honor_damage),
                        value = honor.damageValue,
                        unit = stringResource(Res.string.my_challenge_honor_point_unit),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.padding(top = 6.dp)) {
                    HonorStat(
                        label = stringResource(Res.string.my_challenge_honor_hurt),
                        value = honor.hurtValue,
                        unit = stringResource(Res.string.my_challenge_honor_point_unit),
                        modifier = Modifier.weight(1f),
                    )
                    HonorStat(
                        label = stringResource(Res.string.my_challenge_honor_crown),
                        value = honor.hornorCnt,
                        unit = stringResource(Res.string.my_challenge_honor_crown_unit),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HonorStat(label: String, value: Int?, unit: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value?.toString() ?: "—",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, bottom = 1.dp),
            )
        }
    }
}

@Composable
private fun ScheduleRow(
    schedule: GcgSchedule,
    selected: Boolean,
    summary: ChallengeWinSummary?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = schedule.name ?: stringResource(Res.string.my_challenge_entry),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            StreakLabel(summary)
        }
    }
}

@Composable
private fun StreakLabel(summary: ChallengeWinSummary?) {
    val text = when (val outcome = summary?.outcome) {
        null -> "—"
        is ChallengeOutcome.Wins -> stringResource(Res.string.my_challenge_streak, outcome.count)
        ChallengeOutcome.ZeroWins -> stringResource(Res.string.my_challenge_zero_win)
        ChallengeOutcome.NotJoined -> stringResource(Res.string.my_challenge_not_joined)
    }
    val color = when (summary?.outcome) {
        is ChallengeOutcome.Wins -> MaterialTheme.colorScheme.primary
        ChallengeOutcome.ZeroWins -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.outline
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
    )
}
