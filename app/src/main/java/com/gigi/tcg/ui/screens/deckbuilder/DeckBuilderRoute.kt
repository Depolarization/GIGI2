// 组牌器页面骨架（V59）：主体 = 卡池（角色 / 行动牌 + 筛选），底部常驻抽屉「当前牌组」+ 产出动作。
// 结构照胜冠之试页的 BottomSheetScaffold dock：主体拿 scaffold 给的 padding(bottom = peek)，
// 外框尺寸不随抽屉展开变化；抽屉 skipHiddenState（拖到底只收起、不会被拖没——它是本页的牌组面板，必须常驻）。
// 二级页不包 Scaffold：标题与返回箭头由主壳顶栏给（route 已登记进 MY_SUBPAGE_TITLES）。

package com.gigi.tcg.ui.screens.deckbuilder

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.R
import com.gigi.tcg.i18n.apiErrorText
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.screens.my.dockPeekHeightDp
import kotlinx.coroutines.launch

/**
 * 组牌器入口。[onOpenCard] 上抛图鉴 contentId，由宿主 push 到卡牌详情（组牌器留在返回栈，草稿不丢）。
 * [onShowExportResult] 是主壳的导出结果出口（Snackbar + 「查看」→ 相册），与「我的卡组」同一条链路。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckBuilderRoute(
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (String, List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: DeckBuilderViewModel = viewModel(factory = DeckBuilderViewModel.factory(app))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showToast = LocalToast.current
    val showToastAction = LocalToastAction.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var clearOpen by rememberSaveable { mutableStateOf(false) }

    // 一次性提示 → Snackbar。文案在组合期取好：stringResource 不能进 collect 这种普通 lambda
    val importDoneText = stringResource(R.string.deckbuilder_import_done)
    val importRemovedInvalidText = stringResource(R.string.deckbuilder_import_done_removed_invalid)
    val importRemovedMismatchText = stringResource(R.string.deckbuilder_import_done_removed_mismatch)
    val importNotRecognizedText = stringResource(R.string.deckbuilder_import_not_recognized)
    val importInvalidText = stringResource(R.string.deckbuilder_import_invalid)
    val clearedText = stringResource(R.string.deckbuilder_cleared)
    val roleLimitText = stringResource(R.string.deckbuilder_role_limit_hint)
    val actionLimitText = stringResource(R.string.deckbuilder_action_limit_hint)
    val codeCopiedText = stringResource(R.string.deckbuilder_code_copied)
    val shareLabel = stringResource(R.string.action_share)
    LaunchedEffect(
        importDoneText,
        importRemovedInvalidText,
        importRemovedMismatchText,
        importNotRecognizedText,
        importInvalidText,
        clearedText,
        roleLimitText,
        actionLimitText,
        codeCopiedText,
        shareLabel,
    ) {
        viewModel.notices.collect { notice ->
            when (notice) {
                // V59：分享码生成成功 → 写剪贴板 + 带「分享」action 的 Snackbar（与「我的卡组」同款）
                is DeckNotice.CodeReady -> {
                    @Suppress("DEPRECATION")
                    clipboard.setText(AnnotatedString(notice.code))
                    showToastAction(codeCopiedText, shareLabel, SnackbarDuration.Short) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, notice.code)
                        }
                        context.startActivity(Intent.createChooser(send, shareLabel))
                    }
                }
                else -> showToast(
                    when (notice) {
                        is DeckNotice.Imported -> when (importMessageKind(notice.filterType)) {
                            IMPORT_MESSAGE_REMOVED_INVALID -> importRemovedInvalidText
                            IMPORT_MESSAGE_REMOVED_MISMATCH -> importRemovedMismatchText
                            else -> importDoneText
                        }
                        is DeckNotice.ImportRejected -> if (notice.invalid) importInvalidText else importNotRecognizedText
                        is DeckNotice.Failed -> apiErrorText(notice.throwable)
                        DeckNotice.Cleared -> clearedText
                        DeckNotice.RoleLimitReached -> roleLimitText
                        DeckNotice.ActionLimitReached -> actionLimitText
                        // 带数量的提示只能走 context.getString（组合期拿不到参数化的 stringResource）
                        is DeckNotice.RemovedAfterRoleChange ->
                            context.getString(R.string.deckbuilder_removed_after_role, notice.count)
                        // CodeReady 已在上面的分支处理；这里不会到达，补全只为 when 穷尽
                        is DeckNotice.CodeReady -> codeCopiedText
                    },
                )
            }
        }
    }

    val sheetState = rememberStandardBottomSheetState(skipHiddenState = true)
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    // 判「是否展开」读 targetValue：它是快照状态（可在组合里观察）；currentValue 只是普通字段，拖拽中不会触发重组
    val sheetExpanded = sheetState.targetValue == SheetValue.Expanded
    // 展开态按系统返回先收起抽屉，再按一次才离开页面（口径同 gitcg-tool：先关牌组面板再回上一页）
    BackHandler(enabled = sheetExpanded) {
        scope.launch { sheetState.partialExpand() }
    }

    // V59 产出：导出图标题 = 三名角色名（**三个都拿到才用**，否则回落「组牌器」，见 deckTitleFor）
    val entryLabel = stringResource(R.string.deckbuilder_entry)
    val deckTitle = deckTitleFor(state.draft.roleIds, state.cards, entryLabel)
    val exporter = rememberDeckExportAction(
        draft = state.draft,
        cards = state.cards,
        nickname = viewModel.sessionNickname(),
        uid = viewModel.sessionUid(),
        enabled = state.canProduce && !state.busy,
        deckTitle = deckTitle,
        deckLabel = entryLabel,
        onResult = onShowExportResult,
    )

    BottomSheetScaffold(
        modifier = modifier,
        scaffoldState = scaffoldState,
        sheetPeekHeight = dockPeekHeightDp(),
        // 透明口径同胜冠之试页：页面本身无底色，保留 surface 在深色主题下会多出一块底板
        containerColor = Color.Transparent,
        sheetContent = {
            DeckDrawer(
                state = state,
                exporting = exporter.exporting,
                onExpand = {
                    scope.launch { sheetState.expand() }
                },
                onImport = { importOpen = true },
                onClear = { clearOpen = true },
                onGenerateCode = viewModel::generateShareCode,
                onExportImage = exporter.run,
                onRetryResolve = viewModel::retryResolveCards,
                onOpenCard = { card ->
                    card.wikiContentId?.let(onOpenCard)
                },
                onRemoveRole = viewModel::toggleRoleCard,
                onRemoveOne = viewModel::removeOneActionCard,
                onRemoveAll = viewModel::removeAllActionCards,
            )
        },
        content = { bodyPadding ->
            DeckPool(
                state = state,
                onSelectTab = viewModel::selectTab,
                onElementFilter = viewModel::setElementFilter,
                onTypeFilter = viewModel::setTypeFilter,
                onTagFilter = viewModel::setTagFilter,
                onCostFilter = viewModel::setCostFilter,
                onToggleRole = viewModel::toggleRoleCard,
                onToggleAction = viewModel::toggleActionCard,
                onOpenCard = { card -> card.wikiContentId?.let(onOpenCard) },
                onRetry = viewModel::retryResolveCards,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bodyPadding),
            )
        },
    )

    if (importOpen) {
        DeckImportDialog(
            onDismiss = { importOpen = false },
            onConfirm = { code ->
                importOpen = false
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
}
