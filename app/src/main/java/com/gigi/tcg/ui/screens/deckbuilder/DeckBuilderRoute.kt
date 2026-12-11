// 组牌器页面骨架（V61）：主体 = 卡池（搜索 / 筛选 / 排序 + 分区卡面网格），
// 底部常驻抽屉「当前牌组」+ 标题行 undo / redo / ⋯。
// 结构照胜冠之试页的 BottomSheetScaffold dock：主体拿 scaffold 给的 padding(bottom = peek)，
// 外框尺寸不随抽屉展开变化；抽屉 skipHiddenState（拖到底只收起、不会被拖没）。
// 二级页不包 Scaffold：标题与返回箭头由主壳顶栏给（route 已登记进 MY_SUBPAGE_TITLES）。

package com.gigi.tcg.ui.screens.deckbuilder

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.R
import com.gigi.tcg.domain.deck.DeckImportInvalid
import com.gigi.tcg.i18n.apiErrorText
import com.gigi.tcg.ui.components.LocalToast
import kotlinx.coroutines.launch

/**
 * 组牌器入口。[onOpenCard] 上抛图鉴 contentId，由宿主 push 到卡牌详情（组牌器留在返回栈，草稿不丢）。
 * [onShowExportResult] 是主壳的导出结果出口（Snackbar + 「查看」→ 相册），与「我的卡组」同一条链路。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckBuilderRoute(
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (String, List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
    /** 胜冠战绩回放：非空 = 只读标准组牌器（卡池可浏览，所有编辑入口收起） */
    readOnlySeed: ReadOnlyDeckSeed? = null,
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: DeckBuilderViewModel = viewModel(
        factory = if (readOnlySeed != null) {
            DeckBuilderViewModel.readOnlyFactory(app, readOnlySeed)
        } else {
            DeckBuilderViewModel.factory(app)
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showToast = LocalToast.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var clearOpen by rememberSaveable { mutableStateOf(false) }
    var shareCode by rememberSaveable { mutableStateOf<String?>(null) }
    var drawerScrollReset by remember { mutableIntStateOf(0) }
    var expandAfterImport by remember { mutableStateOf(false) }

    // 一次性提示：导入成功只在 UI 上关对话框 / 展开抽屉，不弹任何文案；失败留在对话框内联。
    LaunchedEffect(Unit) {
        viewModel.notices.collect { notice ->
            when (notice) {
                is DeckNotice.CodeReady -> shareCode = notice.code
                is DeckNotice.Imported -> {
                    importOpen = false
                    importError = null
                    expandAfterImport = true
                }
                is DeckNotice.ImportRejected -> {
                    if (importOpen) importError = context.getString(importErrorRes(notice.reason))
                }
                is DeckNotice.Failed -> {
                    if (importOpen) {
                        importError = apiErrorText(notice.throwable)
                    } else {
                        showToast(apiErrorText(notice.throwable))
                    }
                }
            }
        }
    }

    val sheetState = rememberStandardBottomSheetState(
        // 胜冠卡组进入即展开，直接看到 3 名角色与行动牌；普通组牌器仍保持收起态。
        initialValue = if (readOnlySeed != null) SheetValue.Expanded else SheetValue.PartiallyExpanded,
        skipHiddenState = true,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    LaunchedEffect(expandAfterImport) {
        if (expandAfterImport) {
            drawerScrollReset++
            sheetState.expand()
            // 先等 expand() 走完再清标记：在同一个 effect 里提前改 key 会取消自己，抽屉永远展不开
            expandAfterImport = false
        }
    }
    // 手势提示与返回键仍按「目标态是否展开」判断；sheet 的圆角不再依赖它（改由 DeckSheetShape 跟手）
    val sheetExpanded = sheetState.targetValue == SheetValue.Expanded
    val hintPrefs = remember { context.getSharedPreferences("deckbuilder_ui", Context.MODE_PRIVATE) }
    var actionLayoutName by rememberSaveable {
        mutableStateOf(storedActionLayout(hintPrefs))
    }
    val actionLayout = if (actionLayoutName == "merged") DeckActionLayout.Merged else DeckActionLayout.Flat
    val toggleActionLayout = {
        val next = if (actionLayout == DeckActionLayout.Flat) DeckActionLayout.Merged else DeckActionLayout.Flat
        val nextName = next.name.lowercase()
        actionLayoutName = nextName
        hintPrefs.edit().putString("action_card_layout", nextName).apply()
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
            readOnly = state.readOnly,
        )
    }
    // 展开态按系统返回先收起抽屉，再按一次才离开页面（口径同 gitcit-tool：先关牌组面板再回上一页）
    BackHandler(enabled = sheetExpanded) {
        scope.launch { sheetState.partialExpand() }
    }

    // 导出图标题 = 三名角色名（三个都拿到才用，否则回落「组牌器」，见 deckTitleFor）。
    // 分区标题用 DeckImageExport 的默认「出战阵容 / 出战牌组」，不再由 Route 覆盖成角色名。
    val entryLabel = stringResource(R.string.deckbuilder_entry)
    val deckTitle = deckTitleFor(state.draft.roleIds, state.cards, entryLabel)
    val deckLabel = if (state.readOnly) stringResource(R.string.my_challenge_deck_title) else entryLabel
    val footerTitleLines = if (state.readOnly && readOnlySeed != null) {
        listOfNotNull(
            stringResource(R.string.my_challenge_entry),
            readOnlySeed.scheduleName.trim().ifBlank { null },
        )
    } else {
        emptyList()
    }
    val exporter = rememberDeckExportAction(
        draft = state.draft,
        cards = state.cards,
        nickname = viewModel.sessionNickname(),
        uid = viewModel.sessionUid(),
        enabled = state.canProduce && !state.busy,
        deckTitle = deckTitle,
        deckLabel = deckLabel,
        footerTitleLines = footerTitleLines,
        onResult = onShowExportResult,
    )

    Column(modifier = modifier.fillMaxSize()) {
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
                    DeckDrawer(
                        state = drawerState,
                        actionLayout = actionLayout,
                        exporting = exporter.exporting,
                        scrollResetToken = drawerScrollReset,
                        modifier = Modifier.height(drawerContentHeight),
                        onExpand = { scope.launch { sheetState.expand() } },
                        onImport = { importOpen = true },
                        onClear = { clearOpen = true },
                        onGenerateCode = viewModel::generateShareCode,
                        onExportImage = exporter.run,
                        onToggleActionLayout = toggleActionLayout,
                        onOpenCard = { card -> state.wikiId(card)?.let(onOpenCard) },
                        onRemoveRole = viewModel::removeRoleCard,
                        onRemoveOne = viewModel::removeOneActionCard,
                        onRemoveAll = viewModel::removeAllActionCards,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                    )
                },
            ) { bodyPadding ->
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
                onOpenCard = { card -> state.wikiId(card)?.let(onOpenCard) },
                onRetry = viewModel::retryResolveCards,
                readOnly = state.readOnly,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bodyPadding),
            )
        }
        }
    }

    if (importOpen) {
        DeckImportDialog(
            existingRoleCount = state.draft.roleIds.size,
            existingActionCount = state.draft.actionIds.size,
            errorText = importError,
            importing = state.busy,
            onTextChange = { importError = null },
            onDismiss = { importOpen = false },
            onConfirm = { code ->
                importError = null
                viewModel.importCode(code)
            },
        )
    }
    if (clearOpen) {
        AlertDialog(
            onDismissRequest = { clearOpen = false },
            text = { Text(stringResource(R.string.deckbuilder_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearOpen = false
                        viewModel.clear()
                    },
                ) {
                    Text(stringResource(R.string.deckbuilder_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearOpen = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // V60/P0：分享码在二级面板里展示 / 复制 / 分享；草稿不变时复用 ViewModel 缓存
    DeckShareCodeSheet(code = shareCode, onDismiss = { shareCode = null })
}

private fun storedActionLayout(prefs: android.content.SharedPreferences): String =
    if (prefs.getString("action_card_layout", null) == "merged") "merged" else "flat"

private fun importErrorRes(reason: DeckImportInvalid?): Int = when (reason) {
    DeckImportInvalid.TOO_MANY_ROLES -> R.string.deckbuilder_import_too_many_roles
    DeckImportInvalid.TOO_MANY_ACTIONS -> R.string.deckbuilder_import_too_many_actions
    DeckImportInvalid.TOO_MANY_COPIES -> R.string.deckbuilder_import_too_many_copies
    null -> R.string.deckbuilder_import_not_recognized
}
