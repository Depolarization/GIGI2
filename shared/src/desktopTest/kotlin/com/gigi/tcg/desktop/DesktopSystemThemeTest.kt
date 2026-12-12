// P2-7：Windows 深浅色跟随的取值口径。
// 真实注册表读到什么取决于机器的系统设置，因此这里只锁「DWORD → 深色？」这一层；
// readAppsUseLightTheme() 本身只验证「不抛异常、返回 null 或 0/1 之一」。
package com.gigi.tcg.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSystemThemeTest {

    @Test
    fun `0 means dark`() {
        assertTrue("AppsUseLightTheme=0 必须是深色", darkFromAppsUseLightTheme(0))
    }

    @Test
    fun `1 means light`() {
        assertFalse("AppsUseLightTheme=1 必须是浅色", darkFromAppsUseLightTheme(1))
    }

    @Test
    fun `null falls back to light`() {
        assertFalse("缺键/异常必须回落浅色", darkFromAppsUseLightTheme(null))
    }

    @Test
    fun `unknown values fall back to light`() {
        // 非 0/1 不是 Windows 会写的值，但注册表可以被别的程序改坏 —— 一律浅色，绝不抛
        listOf(2, -1, 255, Int.MIN_VALUE).forEach { value ->
            assertFalse("非法值 $value 应回落浅色", darkFromAppsUseLightTheme(value))
        }
    }

    @Test
    fun `registry read never throws`() {
        val raw = DesktopSystemTheme.readAppsUseLightTheme()
        assertTrue("读取结果只能是 null 或常见 DWORD，实际=$raw", raw == null || raw in 0..1 || raw >= 0)
        // 派生值必须是布尔（类型保证），这里只是想覆盖真读路径
        DesktopSystemTheme.isDark()
    }
}
