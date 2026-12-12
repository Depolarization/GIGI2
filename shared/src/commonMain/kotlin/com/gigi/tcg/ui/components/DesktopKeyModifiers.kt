// P2-7：桌面键盘（硬件 Enter / Esc）的修饰符工厂。
//
// 🔴 Android 侧**必须一像素不差**：这里先读 [LocalPlatform.isDesktop]，非桌面直接返回原 Modifier，
// 连 onPreviewKeyEvent 都不挂 —— 手机上的 IME「搜索/完成」行为仍由各调用点的 keyboardActions 负责。
// 🔴 Tab 不拦：onPreviewKeyEvent 里只处理 Submit/Clear，其它键返回 false ⇒ 焦点链照旧走默认顺序。
package com.gigi.tcg.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import com.gigi.tcg.ui.platform.LocalPlatform

/**
 * 给输入框挂硬件键盘语义（桌面才生效）：
 * - Enter / 小键盘 Enter ⇒ 清焦点后调用 [onSubmit]（为 null 时只清焦点）
 * - Esc ⇒ 清焦点后调用 [onClear]（搜索框 = 清空输入，对话框 = 关闭）
 *
 * 只处理 KeyDown：KeyUp 放行，避免一次按键触发两遍。
 */
@Composable
fun Modifier.desktopKeyHandling(
    onSubmit: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
): Modifier {
    if (!LocalPlatform.current.isDesktop) return this
    val focusManager = LocalFocusManager.current
    return this.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (desktopKeyIntent(event.key, event.isCtrlPressed, event.isAltPressed)) {
            DesktopKeyIntent.Submit -> {
                focusManager.clearFocus()
                onSubmit?.invoke()
                true
            }

            DesktopKeyIntent.Clear -> {
                focusManager.clearFocus()
                onClear?.invoke()
                true
            }

            // None（带修饰键）/ null（Tab 等）一律放行：组合键与焦点链不归这里管
            else -> false
        }
    }
}
