// 桌面侧 actual（P2-6）：右键在指针位置弹出 Compose 原生上下文菜单。
//
// 用 androidx.compose.foundation.ContextMenuArea（desktop 专有）：它自带
// 「右键打开 / 点空白或 Esc 关闭 / 指针处定位」，比手搓 pointerInput + Popup 少一堆边界。
// 菜单项来自调用点，动作一律复用原业务回调（长按语义不变，只是多了一个入口）。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem as FoundationContextMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Composable
actual fun DesktopContextMenuArea(
    items: List<ContextMenuItem>,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // 空菜单不挂 ContextMenuArea：否则右键会被吞掉（没有可选项还挡住系统菜单），
    // 且多一层布局节点。桌面但该条目没有可用动作时，行为应与普通内容一致。
    if (items.isEmpty()) {
        content()
        return
    }
    // items 每次组合都是新 list，用 label+enabled 做 key 让 foundation 侧少重建
    val menuItems = remember(items) {
        items.map { item ->
            FoundationContextMenuItem(item.label) {
                if (item.enabled) item.onClick()
            }
        }
    }
    ContextMenuArea(items = { menuItems }) {
        content()
    }
}
