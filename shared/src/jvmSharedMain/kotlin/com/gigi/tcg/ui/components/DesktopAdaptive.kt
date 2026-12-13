// 桌面交互件（P2-6）：刷新按钮 / 翻页箭头 / 宽窗内容列。
//
// 一条铁律：**Android 不能因此多出控件、也不能改观感**。
// 所以凡是「手机上原本没有」的控件，一律由 [LocalPlatform.isDesktop] 门控（渲染期直接返回，
// 不占位、不影响布局）；Home 那个本来就双端都有的刷新图标则保持原样出现。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.cd_refresh
import com.gigi.tcg.shared.generated.card_detail_pager_next
import com.gigi.tcg.shared.generated.card_detail_pager_prev
import com.gigi.tcg.ui.layout.DESKTOP_CONTENT_MAX_WIDTH_DP
import com.gigi.tcg.ui.platform.LocalPlatform
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * 刷新按钮本体：刷新中换成 16dp 转圈并禁用（防重复发起）。
 * 双端通用 —— 只有调用点决定「要不要给手机也显示」。
 */
@Composable
fun RefreshAction(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 转圈只在桌面生效：手机上「图标瞬间变菊花」属于本棒不该碰的观感变化
    val desktop = LocalPlatform.current.isDesktop
    val busy = desktop && refreshing
    IconButton(onClick = onClick, enabled = !busy, modifier = modifier) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(Icons.Outlined.Refresh, contentDescription = stringResource(Res.string.cd_refresh))
        }
    }
}

/** 桌面才出现的刷新按钮（Rank / My / CardStats 顶栏用；手机上不占位） */
@Composable
fun DesktopRefreshAction(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!LocalPlatform.current.isDesktop) return
    RefreshAction(refreshing = refreshing, onClick = onClick, modifier = modifier)
}

/**
 * Pager 左右箭头（桌面）：与 Tab / 指示器同一行，到头禁用。
 * 手机上直接返回 ⇒ 手势与 Tab 点击仍是唯一翻页方式，布局一像素都不变。
 */
@Composable
fun PagerArrows(
    pagerState: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    if (!LocalPlatform.current.isDesktop) return
    if (pageCount <= 1) return
    val scope = rememberCoroutineScope()
    val lastIndex = (pageCount - 1).coerceAtLeast(0)
    val current = pagerState.currentPage.coerceIn(0, lastIndex)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = {
                scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) }
            },
            enabled = current > 0,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(Res.string.card_detail_pager_prev),
            )
        }
        IconButton(
            onClick = {
                scope.launch { pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(lastIndex)) }
            },
            enabled = current < lastIndex,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(Res.string.card_detail_pager_next),
            )
        }
    }
}

/**
 * 宽窗内容列：桌面且窗口够宽时把内容夹到 [maxWidth] 并水平居中，
 * 背景（Scaffold / 根容器铺的底色）仍是全宽。
 *
 * 默认用全站 1200dp 的宽窗基调；账户页这类「设置列表」按设计稿收窄到 680dp，
 * 避免每行控件被拉到 1200 时标题与尾注隔得太远。
 *
 * 窄窗（手机、以及桌面缩到 maxWidth 以下）时完全等价于「原样渲染」，不引入额外留白。
 */
@Composable
fun DesktopContentFrame(
    modifier: Modifier = Modifier,
    maxWidth: Dp = DESKTOP_CONTENT_MAX_WIDTH_DP.dp,
    content: @Composable () -> Unit,
) {
    val desktop = LocalPlatform.current.isDesktop
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                // 顺序要紧：widthIn 在外、fillMaxWidth 在内 ⇒ 先夹到 maxWidth，再填满这段宽
                .then(if (desktop) Modifier.fillMaxHeight().widthIn(max = maxWidth) else Modifier)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}
