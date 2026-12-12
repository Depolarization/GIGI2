// 平台能力入口（P1-4a / P1-4c）：UI 层原先直接用 Android API 的事——剪贴板、打开链接、分享、
// 打开相册、运行时权限——收成一个接口，页面只认 [LocalPlatform]，各平台各自实现。
//
// 约定：
// - 接口只声明迁移后的 UI **当下真正用到**的成员；不做「先铺一套全集再慢慢用」。
// - Android 实现在 :app（ui/platform/AndroidGigiPlatform.kt），由 MainActivity 的 setContent 提供；
//   桌面实现在 shared 的 desktopMain（ui/platform/DesktopGigiPlatform.kt），由 Main.kt 提供。
// - 默认工厂直接抛错：漏 provide 时应该在首帧就炸出「谁没装」，而不是静默 no-op。
// - P1-4c 新增的三个成员都给了**平台无关的安全默认**（退化打开链接 / 无需权限 / 直接放行），
//   老实现不改也能编译；各平台按需覆写。
package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

interface GigiPlatform {
    /** 复制纯文本到系统剪贴板（如分享码 / UID） */
    fun copyToClipboard(text: String)

    /** 用系统默认浏览器/应用打开外链；false = 本机没有可处理的应用（调用方兜底复制链接） */
    fun openUrl(url: String): Boolean

    /** 调起系统分享面板分享纯文本 */
    fun share(text: String)

    /**
     * 打开系统相册/看图应用，定位到刚落到相册的那张图。
     * [uri] 是落盘后拿到的 MediaStore 地址字符串（Android 侧解析成 Uri 走 ACTION_VIEW）。
     * 默认退化为 [openUrl]：桌面没有相册概念，交给默认看图程序打开即可。
     */
    fun openInGallery(uri: String) {
        openUrl(uri)
    }

    /** 写相册/公共目录是否还需要运行时权限（Android API < 29 为 true；桌面恒 false） */
    val needsLegacyStoragePermission: Boolean get() = false

    /**
     * 是否桌面端（P2-6）：鼠标/宽窗那套桌面专用交互（刷新按钮、翻页箭头、右键菜单、内容限宽）
     * 只按这一个开关判定，**不要**在页面里散落判断 `Platform.env.platformName`。
     */
    val isDesktop: Boolean get() = false

    /**
     * 返回一个「申请写相册权限」的触发器：调用后启动系统授权流程，
     * 结果经 `onResult(granted)` 回调；**无需权限或已授权时立即回调 true**。
     * 默认实现直接放行（桌面恒有权限）。
     */
    @Composable
    fun rememberStoragePermissionRequest(): (onResult: (Boolean) -> Unit) -> Unit = { onResult ->
        onResult(true)
    }
}

val LocalPlatform = staticCompositionLocalOf<GigiPlatform> {
    error("LocalPlatform 未提供：Android 侧见 MainActivity，桌面侧见 Main.kt")
}
