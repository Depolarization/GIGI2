// 下拉刷新的平台分流（2026-12-16 用户第五轮报障）：
//   桌面端「鼠标滚轮滚到顶再继续滚」会被 PullToRefreshBox 当成下拉手势 ⇒ 列表顶部凭空转一个刷新圈
//   （排行榜天梯积分列表、卡牌统计都复现）。桌面本来就有右上角刷新按钮（DesktopRefreshAction），
//   所以**桌面端根本不挂这个手势区**；安卓端保留（手指下拉是明确意图，不是误触）。
//
// 为什么不是「给 PullToRefreshBox 加个 enabled 开关」：material3 1.3.2 的 PullToRefreshBox 没有
// enabled 参数（CardStatsRoute 里已有同样的结论），只能靠包不包这一层来分流。
//
// 为什么不让每个页面各写 if：三处（首页 / 排行榜 / 卡牌统计）的包裹位置各不相同（weight / fillMaxSize），
// 一旦各写一遍，就很容易再漏一处；统一收在这里，闸门只认这一个入口。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gigi.tcg.ui.platform.LocalPlatform

/**
 * 列表页的「下拉刷新」容器：桌面端退化成普通容器（不响应下拉），安卓端才包 [PullToRefreshBox]。
 *
 * @param isRefreshing 仅安卓端使用：是否显示下拉圈（桌面端的进度体现在刷新按钮里）
 * @param onRefresh 仅安卓端使用：下拉触发
 * @param modifier 与原 [PullToRefreshBox] 同义（`fillMaxSize` / `weight(1f)` 都照传）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRefreshHost(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (LocalPlatform.current.isDesktop) {
        // 桌面：普通容器。内容自己铺满（与原 P2R 内容区的约束一致：有界高、可滚动）
        Box(modifier = modifier) { content() }
        return
    }
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        content()
    }
}