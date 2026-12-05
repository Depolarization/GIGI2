// 组牌器页面骨架（V57）：主体（V58 接卡池，目前是占位空态）+ 常驻底部抽屉「当前牌组」。
// 结构照胜冠之试页的 BottomSheetScaffold dock：主体拿 scaffold 给的 padding(bottom = peek)，
// 外框尺寸不随抽屉展开变化；抽屉 skipHiddenState（拖到底只收起、不会被拖没——它是本页的牌组面板，必须常驻）。
// 二级页不包 Scaffold：标题与返回箭头由主壳顶栏给（route 已登记进 MY_SUBPAGE_TITLES）。

package com.gigi.tcg.ui.screens.deckbuilder

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.R
import com.gigi.tcg.i18n.apiErrorText
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.screens.my.dockPeekHeightDp
import kotlinx.coroutines.launch

/**
 * 组牌器入口。[onOpenCard] 上抛图鉴 contentId，由宿主 push 到卡牌详情（组牌器留在返回栈，草稿不丢）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckBuilderRoute(
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: DeckBuilderViewModel = viewModel(factory = DeckBuilderViewModel.factory(app))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showToast = LocalToast.current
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
    LaunchedEffect(
        importDoneText,
        importRemovedInvalidText,
        importRemovedMismatchText,
        importNotRecognizedText,
        importInvalidText,
        clearedText,
    ) {
        viewModel.notices.collect { notice ->
            showToast(
                when (notice) {
                    is DeckNotice.Imported -> when (importMessageKind(notice.filterType)) {
                        IMPORT_MESSAGE_REMOVED_INVALID -> importRemovedInvalidText
                        IMPORT_MESSAGE_REMOVED_MISMATCH -> importRemovedMismatchText
                        else -> importDoneText
                    }
                    is DeckNotice.ImportRejected -> if (notice.invalid) importInvalidText else importNotRecognizedText
                    is DeckNotice.Failed -> apiErrorText(notice.throwable)
                    DeckNotice.Cleared -> clearedText
                },
            )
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

    BottomSheetScaffold(
        modifier = modifier,
        scaffoldState = scaffoldState,
        sheetPeekHeight = dockPeekHeightDp(),
        // 透明口径同胜冠之试页：页面本身无底色，保留 surface 在深色主题下会多出一块底板
        containerColor = Color.Transparent,
        sheetContent = {
            DeckDrawer(
                state = state,
                onExpand = {
                    scope.launch { sheetState.expand() }
                },
                onImport = { importOpen = true },
                onClear = { clearOpen = true },
                onRetryResolve = viewModel::retryResolveCards,
                onOpenCard = { card ->
                    card.wikiContentId?.let(onOpenCard)
                },
            )
        },
        content = { bodyPadding ->
            DeckPoolPlaceholder(
                busy = state.busy,
                onImport = { importOpen = true },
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

/**
 * 主体占位（V57）：卡池在 V58 接入，这里给出唯一的入口动作「导入」，
 * 解码在途时顶部一条线性进度（按钮已禁点，进度让等待可见）。
 */
@Composable
private fun DeckPoolPlaceholder(busy: Boolean, onImport: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 空态样式沿用 StateViews.EmptyState 的口径（图标 + 标题 + 描述）；它会把 fillMaxWidth 写在
                // 入参 modifier 之后盖掉调用方的约束，且这里还要放一个按钮，所以就地排、不去改公开组件
                Icon(
                    imageVector = Icons.Outlined.Style,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                Text(
                    text = stringResource(R.string.deckbuilder_pool_placeholder_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.deckbuilder_pool_placeholder_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
                )
                OutlinedButton(onClick = onImport, enabled = !busy) {
                    Text(stringResource(R.string.deckbuilder_import))
                }
            }
        }
    }
}
