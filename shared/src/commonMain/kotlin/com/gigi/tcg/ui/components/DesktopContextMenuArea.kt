// 桌面右键菜单（P2-6）：共用的能力声明。
//
// 为什么是 expect/actual：Android 侧没有任何「指针右键」概念，直接放行 content() 即可；
// 桌面侧才需要 androidx.compose.foundation 的 ContextMenuArea（desktop 专有 API，不能进 commonMain）。
package com.gigi.tcg.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 一条右键菜单项。动作**必须复用原长按/点击业务回调**，不要为了菜单再抄一份业务代码。
 * [enabled] = false 时菜单项仍显示但不响应（与常驻菜单的可发现性一致）。
 */
data class ContextMenuItem(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * 给 [content] 挂一层右键菜单。桌面：在指针处弹出（不放行系统浏览器右键菜单）；
 * Android：直接渲染 [content]，**不抢长按**（长按手势仍归各条目自己的 combinedClickable）。
 */
@Composable
expect fun DesktopContextMenuArea(
    items: List<ContextMenuItem>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
)
