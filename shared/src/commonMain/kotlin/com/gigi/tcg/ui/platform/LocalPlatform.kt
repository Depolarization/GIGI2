// 平台能力入口（P1-4a）：UI 层原先直接用 Android API 的三件事——剪贴板、打开链接、分享——
// 收成一个接口，页面只认 [LocalPlatform]，各平台各自实现。
//
// 约定：
// - 接口只声明 Rank 竖切**当下真正用到**的成员，随迁移推进再逐个补；
//   不做「先铺一套全集再慢慢用」，避免桌面侧被迫先写一堆空实现。
// - Android 实现在 :app（ui/platform/AndroidGigiPlatform.kt），由 MainActivity 的 setContent 提供；
//   桌面实现在 shared 的 desktopMain（ui/platform/DesktopGigiPlatform.kt），由 P0App 提供。
// - 默认工厂直接抛错：漏 provide 时应该在首帧就炸出「谁没装」，而不是静默 no-op。
package com.gigi.tcg.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf

interface GigiPlatform {
    /** 复制纯文本到系统剪贴板（如分享码 / UID） */
    fun copyToClipboard(text: String)

    /** 用系统默认浏览器/应用打开外链 */
    fun openUrl(url: String)

    /** 调起系统分享面板分享纯文本 */
    fun share(text: String)
}

val LocalPlatform = staticCompositionLocalOf<GigiPlatform> {
    error("LocalPlatform 未提供：Android 侧见 MainActivity，桌面侧见 P0App")
}
