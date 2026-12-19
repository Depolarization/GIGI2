// 组牌器页面骨架（V61）：主体 = 卡池（搜索 / 筛选 / 排序 + 分区卡面网格），
// 底部常驻抽屉「当前牌组」+ 标题行 undo / redo / ⋯。
// 结构照胜冠之试页的 BottomSheetScaffold dock：主体拿 scaffold 给的 padding(bottom = peek)，
// 外框尺寸不随抽屉展开变化；抽屉 skipHiddenState（拖到底只收起、不会被拖没）。
// 二级页不包 Scaffold：标题与返回箭头由主壳顶栏给（route 已登记进 SHELL_TITLES）。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.domain.deck.convert.deckTitleFor
import com.gigi.tcg.domain.deck.convert.draftToGcgDeck
import com.gigi.tcg.domain.deck.convert.normalizeShareCode
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.LocalDeckExporter
import com.gigi.tcg.ui.platform.PlatformBackHandler
import com.gigi.tcg.ui.platform.rememberDeckImagePicker

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.deckbuilder_clear
import com.gigi.tcg.shared.generated.deckbuilder_clear_confirm
import com.gigi.tcg.shared.generated.deckbuilder_entry
import com.gigi.tcg.shared.generated.deckbuilder_import_done
import com.gigi.tcg.shared.generated.deckbuilder_import_failed
import com.gigi.tcg.shared.generated.my_challenge_deck_title
import com.gigi.tcg.shared.generated.my_challenge_entry
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.i18n.apiErrorTextLocalized
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.platform.LocalPlatform
import kotlinx.coroutines.launch

/**
 * 组牌器入口。[onOpenCard] 上抛图鉴 contentId，由宿主 push 到卡牌详情（组牌器留在返回栈，草稿不丢）。
 * [onShowExportResult] 是主壳的导出结果出口（Snackbar + 「查看」→ 相册），与「我的卡组」同一条链路。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckBuilderRoute(
    container: GigiContainer,
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (String, List<String>) -> Unit,
    modifier: Modifier = Modifier,
    /** 胜冠战绩回放：非空 = 只读标准组牌器（卡池可浏览，所有编辑入口收起） */
    readOnlySeed: ReadOnlyDeckSeed? = null,
    /** 图码互转带过来的草稿（一次性）；应用后经 [onHandoffConsumed] 通知导航层清空 */
    handoff: DeckBuilderHandoff? = null,
    onHandoffConsumed: () -> Unit = {},
    /** 把卡池加载 / 图片导入中的状态同步给主壳顶栏，由顶栏右侧圆形进度条展示 */
    onTopBarLoadingChange: (Boolean) -> Unit = {},
) {
    val viewModel: DeckBuilderViewModel = viewModel(
        factory = if (readOnlySeed != null) {
            DeckBuilderViewModel.readOnlyFactory(container, readOnlySeed)
        } else {
            DeckBuilderViewModel.factory(container)
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val latestOnTopBarLoadingChange = rememberUpdatedState(onTopBarLoadingChange)
    val showToast = LocalToast.current
    val scope = rememberCoroutineScope()
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var clearOpen by rememberSaveable { mutableStateOf(false) }
    var shareCode by rememberSaveable { mutableStateOf<String?>(null) }
    var drawerScrollReset by remember { mutableIntStateOf(0) }
    var expandAfterImport by remember { mutableStateOf(false) }

    val importSuccessText = stringResource(Res.string.deckbuilder_import_done)
    val importFailedText = stringResource(Res.string.deckbuilder_import_failed)

    // 系统选图器：选中后在本地识别（不上传），与分享码导入共用同一套导入结果提示
    val launchDeckImagePicker = rememberDeckImagePicker { bytes ->
        viewModel.importImage(bytes)
    }

    // 图码互转 handoff：应用草稿并展开抽屉（只消费一次；空草稿不动现有草稿）
    LaunchedEffect(handoff) {
        if (handoff != null) {
            if (handoff.hasContent) {
                viewModel.applyHandoff(handoff)
                expandAfterImport = true
            }
            onHandoffConsumed()
        }
    }

    // 一次性提示：导入成功展开抽屉，成功 / 失败均在底部给一条简洁 Snackbar
    LaunchedEffect(Unit) {
        viewModel.notices.collect { notice ->
            when (notice) {
                is DeckNotice.CodeReady -> shareCode = notice.code
                is DeckNotice.Imported -> {
                    importOpen = false
                    expandAfterImport = true
                    showToast(importSuccessText)
                }
                is DeckNotice.ImageImported -> {
                    expandAfterImport = true
                    showToast(importSuccessText)
                }
                is DeckNotice.ImageImportFailed -> showToast(importFailedText)
                is DeckNotice.ImportRejected -> {
                    importOpen = false
                    showToast(importFailedText)
                }
                is DeckNotice.Failed -> {
                    if (importOpen) {
                        importOpen = false
                        showToast(importFailedText)
                    } else {
                        showToast(apiErrorTextLocalized(notice.throwable))
                    }
                }
            }
        }
    }

    val desktop = LocalPlatform.current.isDesktop
    val sheetState = rememberStandardBottomSheetState(
        // 手机：胜冠卡组进入即展开，普通组牌器仍保持收起态；桌面侧栏常驻，不需要 sheet 档位。
        initialValue = if (!desktop && readOnlySeed != null) SheetValue.Expanded else SheetValue.PartiallyExpanded,
        skipHiddenState = true,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    // 图片导入：手机上先收起抽屉，让卡池空态/结果直接可见；加载态由顶栏圆形进度条展示
    val startImageImport = {
        if (!desktop) scope.launch { sheetState.partialExpand() }
        launchDeckImagePicker()
    }
    LaunchedEffect(expandAfterImport) {
        if (expandAfterImport) {
            drawerScrollReset++
            if (!desktop) sheetState.expand()
            // 先等 expand() 走完再清标记：在同一个 effect 里提前改 key 会取消自己，抽屉永远展不开
            expandAfterImport = false
        }
    }
    // 手势提示与返回键仍按「目标态是否展开」判断；sheet 的圆角不再依赖它（改由 DeckSheetShape 跟手）
    val sheetExpanded = sheetState.targetValue == SheetValue.Expanded
    // P1-4c：纯界面偏好走容器端口（Android 仍是同一份 SharedPreferences）
    val uiPrefs = container.uiPrefs
    var actionLayoutName by rememberSaveable {
        mutableStateOf(storedActionLayout(uiPrefs))
    }
    val actionLayout = if (actionLayoutName == "merged") DeckActionLayout.Merged else DeckActionLayout.Flat
    val toggleActionLayout = {
        val next = if (actionLayout == DeckActionLayout.Flat) DeckActionLayout.Merged else DeckActionLayout.Flat
        val nextName = next.name.lowercase()
        actionLayoutName = nextName
        uiPrefs.put("action_card_layout", nextName)
    }
    val drawerState = remember(
        state.draft,
        state.cards,
        state.roleWikiIndex,
        state.resolving,
        state.resolveFailed,
        state.autoRemovedCount,
        state.canUndo,
        state.canRedo,
        state.busy,
        state.isBlank,
        state.canProduce,
        state.canExportImage,
        state.readOnly,
    ) {
        DeckDrawerUiState(
            draft = state.draft,
            cards = state.cards,
            roleWikiIndex = state.roleWikiIndex,
            resolving = state.resolving,
            resolveFailed = state.resolveFailed,
            autoRemovedCount = state.autoRemovedCount,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            busy = state.busy,
            isBlank = state.isBlank,
            canProduce = state.canProduce,
            canExportImage = state.canExportImage,
            readOnly = state.readOnly,
        )
    }
    // 展开态按系统返回先收起抽屉，再按一次才离开页面（口径同 gitcit-tool：先关牌组面板再回上一页）
    // 桌面是右侧常驻栏，没有可收起的 sheet，不拦截返回。
    PlatformBackHandler(enabled = !desktop && sheetExpanded) {
        scope.launch { sheetState.partialExpand() }
    }

    // 导出图标题 = 三名角色名（三个都拿到才用，否则回落「组牌器」，见 deckTitleFor）。
    // 分区标题用 DeckImageExport 的默认「出战阵容 / 出战牌组」，不再由 Route 覆盖成角色名。
    val entryLabel = stringResource(Res.string.deckbuilder_entry)
    val deckTitle = deckTitleFor(state.draft.roleIds, state.cards, entryLabel)
    val deckLabel = if (state.readOnly) stringResource(Res.string.my_challenge_deck_title) else entryLabel
    val footerTitleLines = if (state.readOnly && readOnlySeed != null) {
        listOfNotNull(
            stringResource(Res.string.my_challenge_entry),
            readOnlySeed.scheduleName.trim().ifBlank { null },
        )
    } else {
        emptyList()
    }
    // P1-4c：导出器由宿主注入（Android = Bitmap 渲染 + MediaStore 落盘；桌面 = P2 提示）
    val exporter = LocalDeckExporter.current(
        DeckExportRequest(
            deck = draftToGcgDeck(state.draft, state.cards) { id -> viewModel.catalogCard(id) },
            deckTitle = deckTitle,
            nickname = viewModel.sessionNickname(),
            uid = viewModel.sessionUid(),
            label = deckLabel,
            footerTitleLines = footerTitleLines,
            // 导出图门槛：草稿里有牌就能导（不满 3+30 时缺位画虚线），不再要求满编
            enabled = state.canExportImage && !state.busy,
        ),
        onShowExportResult,
    )
    // 顶栏右上角统一圆形加载器：卡池加载 / 图片导入 / 导出落盘 都归这同一处「页面加载中」语义
    // （dock 标题行不再自绘进度圈，见 DeckDrawer.DrawerTitleRow）
    val topBarLoading = state.poolLoading || state.imageImporting || exporter.exporting
    DisposableEffect(topBarLoading) {
        latestOnTopBarLoadingChange.value(topBarLoading)
        onDispose {
            if (topBarLoading) latestOnTopBarLoadingChange.value(false)
        }
    }

    if (desktop) {
        // 桌面：左侧「Tab + 卡池」与右侧「当前牌组」并列，牌组不再盖在卡池上。
        // 页面根必须铺不透明底色：NavHost 切换瞬间旧页仍可能在组合里，透明根会把旧页透出来。
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val panelWidth = deckSidePanelWidthDp(maxWidth.value)
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    DeckPoolTabRow(selectedTab = state.poolTab, onSelectTab = viewModel::selectTab)
                    DeckPoolPane(
                        state = state,
                        viewModel = viewModel,
                        onOpenCard = onOpenCard,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
                DeckSidePanel(width = panelWidth) {
                    DeckDrawerPane(
                        state = drawerState,
                        actionLayout = actionLayout,
                        exporting = exporter.exporting,
                        scrollResetToken = drawerScrollReset,
                        onExpand = null,
                        onImport = { importOpen = true },
                        onPickImage = { startImageImport() },
                        onClear = { clearOpen = true },
                        onGenerateCode = viewModel::generateShareCode,
                        onExportImage = exporter.run,
                        onToggleActionLayout = toggleActionLayout,
                        onOpenCard = { card -> state.wikiId(card)?.let(onOpenCard) },
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    } else {
        // 手机：保留底部抽屉；桌面不走这条分支。
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            DeckPoolTabRow(selectedTab = state.poolTab, onSelectTab = viewModel::selectTab)
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                // BottomSheetScaffold 自己再加 48dp 拖拽手柄；内容高度扣掉手柄后，展开态正好铺满 Tab 以下。
                val drawerContentHeight = (maxHeight - 48.dp).coerceAtLeast(48.dp)
                // 圆角不再按 targetValue 硬切：交给 DeckSheetShape 按拖动偏移逐帧取半径（展开 0dp ↔ 收起 28dp）
                val density = LocalDensity.current
                val containerHeightPx = with(density) { maxHeight.toPx() }
                val peekHeightPx = with(density) { DRAWER_PEEK_HEIGHT.toPx() }
                val sheetShape = remember(sheetState, containerHeightPx, peekHeightPx) {
                    DeckSheetShape(
                        sheetState = sheetState,
                        containerHeightPx = containerHeightPx,
                        peekHeightPx = peekHeightPx,
                        cornerRadius = DRAWER_TOP_CORNER,
                    )
                }
                BottomSheetScaffold(
                    modifier = Modifier.fillMaxSize(),
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = DRAWER_PEEK_HEIGHT,
                    sheetShape = sheetShape,
                    // 透明口径同胜冠之试页：页面本身无底色，保留 surface 在深色主题下会多出一块底板
                    containerColor = Color.Transparent,
                    sheetContent = {
                        DeckDrawerPane(
                            state = drawerState,
                            actionLayout = actionLayout,
                            exporting = exporter.exporting,
                            scrollResetToken = drawerScrollReset,
                            onExpand = { scope.launch { sheetState.expand() } },
                            onImport = { importOpen = true },
                            onPickImage = { startImageImport() },
                            onClear = { clearOpen = true },
                            onGenerateCode = viewModel::generateShareCode,
                            onExportImage = exporter.run,
                            onToggleActionLayout = toggleActionLayout,
                            onOpenCard = { card -> state.wikiId(card)?.let(onOpenCard) },
                            viewModel = viewModel,
                            modifier = Modifier.height(drawerContentHeight),
                        )
                    },
                ) { bodyPadding ->
                    DeckPoolPane(
                        state = state,
                        viewModel = viewModel,
                        onOpenCard = onOpenCard,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bodyPadding),
                    )
                }
            }
        }
    }

    if (importOpen) {
        DeckImportDialog(
            importing = state.busy,
            onDismiss = { importOpen = false },
            onConfirm = { raw ->
                val code = normalizeShareCode(raw)
                if (code == null) {
                    importOpen = false
                    showToast(importFailedText)
                } else {
                    viewModel.importCode(code)
                }
            },
        )
    }
    if (clearOpen) {
        AlertDialog(
            onDismissRequest = { clearOpen = false },
            text = { Text(stringResource(Res.string.deckbuilder_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearOpen = false
                        viewModel.clear()
                    },
                ) {
                    Text(stringResource(Res.string.deckbuilder_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearOpen = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    // V60/P0：分享码在二级面板里展示 / 复制 / 分享；草稿不变时复用 ViewModel 缓存
    DeckShareCodeSheet(code = shareCode, onDismiss = { shareCode = null })
}

/**
 * 桌面右侧「当前牌组」常驻栏：固定宽度 + 左侧 1dp 分隔线，不再覆盖卡池。
 * 宽度由 [deckSidePanelWidthDp] 按可用宽推导，保证窄窗仍给卡池留下主要空间。
 */
@Composable
private fun DeckSidePanel(
    width: Dp,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .width(width)
            .fillMaxHeight(),
    ) {
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            content()
        }
    }
}

/** 桌面侧栏宽：约 32% 可用宽，夹在 320–420dp；极窄窗口最多占 55%，避免卡池被挤没。 */
internal fun deckSidePanelWidthDp(availableWidthDp: Float): Dp {
    val preferred = (availableWidthDp * 0.32f).coerceIn(320f, 420f)
    return preferred.coerceAtMost((availableWidthDp * 0.55f).coerceAtLeast(0f)).dp
}

/** 卡池内容（手机/桌面共用）：把 20 多个回调集中在一个地方，避免两套布局各抄一遍。 */
@Composable
private fun DeckPoolPane(
    state: DeckBuilderUiState,
    viewModel: DeckBuilderViewModel,
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    DeckPool(
        state = state,
        onToggleElement = viewModel::toggleElementFilter,
        onClearElements = viewModel::clearElementFilters,
        onToggleWeapon = viewModel::toggleWeaponFilter,
        onClearWeapons = viewModel::clearWeaponFilters,
        onToggleCamp = viewModel::toggleCampFilter,
        onClearCamps = viewModel::clearCampFilters,
        onToggleType = viewModel::toggleTypeFilter,
        onClearTypes = viewModel::clearTypeFilters,
        onToggleTag = viewModel::toggleTagFilter,
        onClearTags = viewModel::clearTagFilters,
        onToggleCost = viewModel::toggleCostFilter,
        onClearCosts = viewModel::clearCostFilters,
        onSetRoleOnlySelected = viewModel::setRoleOnlySelected,
        onSetActionOnlySelected = viewModel::setActionOnlySelected,
        onClearCurrentFilters = viewModel::clearFilters,
        onRoleQueryChange = viewModel::setRoleQuery,
        onActionQueryChange = viewModel::setActionQuery,
        onRoleSortChange = viewModel::setRoleSort,
        onActionSortChange = viewModel::setActionSort,
        onResetFilters = viewModel::resetPoolFilters,
        onCycleRole = viewModel::toggleRoleCard,
        onCycleAction = viewModel::cycleActionCard,
        // P2-6 右键「减一张」：与抽屉 −1 同一入口；只读预览不接（VM 自己也会拦 readOnly）
        onRemoveOneAction = viewModel::removeOneActionCard,
        onOpenCard = { card -> state.wikiId(card)?.let(onOpenCard) },
        onRetry = viewModel::retryResolveCards,
        readOnly = state.readOnly,
        modifier = modifier,
    )
}

/** 当前牌组内容（手机底部抽屉 / 桌面右侧栏共用）。 */
@Composable
private fun DeckDrawerPane(
    state: DeckDrawerUiState,
    actionLayout: DeckActionLayout,
    exporting: Boolean,
    scrollResetToken: Int,
    onExpand: (() -> Unit)?,
    onImport: () -> Unit,
    onPickImage: () -> Unit,
    onClear: () -> Unit,
    onGenerateCode: () -> Unit,
    onExportImage: () -> Unit,
    onToggleActionLayout: () -> Unit,
    onOpenCard: (DeckCard) -> Unit,
    viewModel: DeckBuilderViewModel,
    modifier: Modifier = Modifier,
) {
    DeckDrawer(
        state = state,
        actionLayout = actionLayout,
        exporting = exporting,
        modifier = modifier,
        scrollResetToken = scrollResetToken,
        onExpand = onExpand,
        onImport = onImport,
        onPickImage = onPickImage,
        onClear = onClear,
        onGenerateCode = onGenerateCode,
        onExportImage = onExportImage,
        onToggleActionLayout = onToggleActionLayout,
        onOpenCard = onOpenCard,
        onRemoveRole = viewModel::removeRoleCard,
        onRemoveOne = viewModel::removeOneActionCard,
        onRemoveAll = viewModel::removeAllActionCards,
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
    )
}

private fun storedActionLayout(prefs: UiPrefsPort): String =
    if (prefs.get("action_card_layout") == "merged") "merged" else "flat"
