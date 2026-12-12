// P2-7：桌面键盘意图键位表。KeyEvent 本身离不开真焦点，所以把判定抽成纯函数在这里逐条锁死。
package com.gigi.tcg.ui.components

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopKeyIntentTest {

    @Test
    fun `enter submits`() {
        assertEquals(DesktopKeyIntent.Submit, desktopKeyIntent(Key.Enter, isCtrl = false, isAlt = false))
        assertEquals(
            "小键盘 Enter 与主键盘同义",
            DesktopKeyIntent.Submit,
            desktopKeyIntent(Key.NumPadEnter, isCtrl = false, isAlt = false),
        )
    }

    @Test
    fun `escape clears`() {
        assertEquals(DesktopKeyIntent.Clear, desktopKeyIntent(Key.Escape, isCtrl = false, isAlt = false))
    }

    @Test
    fun `ctrl or alt enter is left to the system`() {
        assertEquals(DesktopKeyIntent.None, desktopKeyIntent(Key.Enter, isCtrl = true, isAlt = false))
        assertEquals(DesktopKeyIntent.None, desktopKeyIntent(Key.Enter, isCtrl = false, isAlt = true))
        assertEquals(DesktopKeyIntent.None, desktopKeyIntent(Key.NumPadEnter, isCtrl = true, isAlt = false))
    }

    @Test
    fun `ctrl or alt escape is left to the system`() {
        assertEquals(DesktopKeyIntent.None, desktopKeyIntent(Key.Escape, isCtrl = true, isAlt = false))
        assertEquals(DesktopKeyIntent.None, desktopKeyIntent(Key.Escape, isCtrl = false, isAlt = true))
    }

    @Test
    fun `tab is never intercepted`() {
        assertNull("Tab 必须走默认焦点链", desktopKeyIntent(Key.Tab, isCtrl = false, isAlt = false))
        assertNull(desktopKeyIntent(Key.Tab, isCtrl = true, isAlt = false))
    }

    @Test
    fun `other keys are ignored`() {
        listOf(Key.Spacebar, Key.Backspace, Key.A, Key.DirectionDown, Key.Unknown).forEach { key ->
            assertNull("$key 不该被键盘语义接管", desktopKeyIntent(key, isCtrl = false, isAlt = false))
        }
    }
}
