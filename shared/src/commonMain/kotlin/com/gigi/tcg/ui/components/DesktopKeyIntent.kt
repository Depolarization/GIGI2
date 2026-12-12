// P2-7：桌面键盘意图的纯口径。
//
// 为什么单独一个纯函数：Compose 的 KeyEvent 只能在有输入焦点时产生，单测造不出来；
// 把「哪个键 + 哪些修饰键 = 什么语义」抽成 (Key, ctrl, alt) -> 意图 之后，
// 就能在 JVM 单测里逐条锁死，UI 只负责把意图接到回调上。
package com.gigi.tcg.ui.components

import androidx.compose.ui.input.key.Key

/** 桌面键盘语义：提交 / 清空 / 认出了但明确不处理（带修饰键的 Enter/Esc） */
enum class DesktopKeyIntent { Submit, Clear, None }

/**
 * 键位表（全部只认**裸按**；组合键一律 [DesktopKeyIntent.None]，交还给系统/输入法）：
 * - Enter / 小键盘 Enter ⇒ [DesktopKeyIntent.Submit]
 * - Esc ⇒ [DesktopKeyIntent.Clear]
 * - 其它（含 Tab：Tab 是焦点链的，必须原样放行）⇒ null
 */
fun desktopKeyIntent(key: Key, isCtrl: Boolean, isAlt: Boolean): DesktopKeyIntent? = when (key) {
    Key.Enter, Key.NumPadEnter ->
        if (isCtrl || isAlt) DesktopKeyIntent.None else DesktopKeyIntent.Submit
    Key.Escape ->
        if (isCtrl || isAlt) DesktopKeyIntent.None else DesktopKeyIntent.Clear
    else -> null
}
