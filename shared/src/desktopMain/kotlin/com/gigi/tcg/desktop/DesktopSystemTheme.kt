// P2-7：Windows 深色/浅色跟随。
//
// 权威来源是注册表（Windows「设置 → 个性化 → 颜色 → 选择默认应用模式」就写在这里）：
//   HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize  AppsUseLightTheme (REG_DWORD)
//   0 = 深色，1 = 浅色；键缺失/读失败一律回落浅色（与系统默认一致，也不至于让人以为渲染坏了）。
//
// 只影响外壳配色；导出图走渲染器的固定色板（StatsLongImage / DeckImage / P0TableImage 都不读主题）。
package com.gigi.tcg.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

object DesktopSystemTheme {
    const val REG_PATH = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
    const val VALUE_NAME = "AppsUseLightTheme"

    /** 轮询间隔：Windows 切换是即时落盘，2s 足够「感觉是实时的」，又不至于白烧 CPU */
    const val POLL_INTERVAL_MS = 2_000L

    /** 读 AppsUseLightTheme 原始 DWORD；读不到（键不存在/无权限/非 Windows）返回 null */
    fun readAppsUseLightTheme(): Int? = runCatching {
        Advapi32Util.registryGetIntValue(
            WinReg.HKEY_CURRENT_USER,
            REG_PATH,
            VALUE_NAME,
        )
    }.getOrNull()

    fun isDark(): Boolean = darkFromAppsUseLightTheme(readAppsUseLightTheme())
}

/**
 * REG_DWORD AppsUseLightTheme → 是否深色。0 = 深色；1 及其它值 = 浅色；null（缺键/异常）= 浅色。
 */
fun darkFromAppsUseLightTheme(value: Int?): Boolean = value == 0
