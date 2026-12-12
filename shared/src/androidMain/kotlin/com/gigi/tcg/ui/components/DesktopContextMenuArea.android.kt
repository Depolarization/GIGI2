// Android 侧 actual（P2-6）：手机上没有鼠标右键，直接用原样渲染 ——
// 长按手势仍由各条目自己的 combinedClickable / onLongClick 承担，这里绝不插入任何手势。
package com.gigi.tcg.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun DesktopContextMenuArea(
    items: List<ContextMenuItem>,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    content()
}
