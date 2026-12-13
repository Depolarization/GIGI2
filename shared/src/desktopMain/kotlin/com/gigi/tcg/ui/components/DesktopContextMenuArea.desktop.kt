// 桌面侧 actual（P2-6，2026-12-13 改为 Material 菜单）：右键在指针位置弹出主题化菜单。
//
// 不再用 androidx.compose.foundation.ContextMenuArea：它默认的 DefaultContextMenuRepresentation
// 固定浅色背景，在 GIGI 深色主题里会出现「白底黑字」的割裂菜单（真窗实测）。
// 改为 Box + pointerInput 捕获右键，再用 Material3 DropdownMenu 渲染 —— 背景/文字/hover
// 全部走 MaterialTheme，深浅主题自动一致；菜单项仍复用调用点的业务回调与 enabled 状态。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun DesktopContextMenuArea(
    items: List<ContextMenuItem>,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // 空菜单不挂右键拦截：否则会把右键事件吞掉，且多一层布局节点。
    if (items.isEmpty()) {
        content()
        return
    }

    var menuOpen by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }
    val density = LocalDensity.current

    Box(
        modifier = modifier.onPointerEvent(PointerEventType.Press) { event ->
            if (!event.buttons.isSecondaryPressed) return@onPointerEvent
            val position = event.changes.firstOrNull()?.position ?: return@onPointerEvent
            menuOffset = with(density) {
                DpOffset(position.x.toDp(), position.y.toDp())
            }
            menuOpen = true
            // 消费右键按下，避免同一事件再触发卡片点击/长按。
            event.changes.forEach { it.consume() }
        },
    ) {
        content()
        if (menuOpen) {
            // DropdownMenu 默认锚在父布局的左下/右下，直接给 offset 会再叠一次「父高度」，
            // 菜单会跑到点击点下方很远。这里在指针处放一个 0dp 锚点，让菜单只从点击位置展开。
            Box(
                modifier = Modifier
                    .offset(x = menuOffset.x, y = menuOffset.y)
                    .size(0.dp),
            ) {
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    items.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.label) },
                            onClick = {
                                menuOpen = false
                                if (item.enabled) item.onClick()
                            },
                            enabled = item.enabled,
                        )
                    }
                }
            }
        }
    }
}
