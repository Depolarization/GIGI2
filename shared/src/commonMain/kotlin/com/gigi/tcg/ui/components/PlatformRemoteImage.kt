// P1-4a：网络图的两个平台钩子（AppImage 的壳留在 commonMain，取图各自实现）。
//
// 为什么不能直接用一套 Coil：:app 的图片栈是 Coil 2（Android-only AAR），桌面域是 Coil 3（KMP）。
// 统一到任一侧都要动 75 个 UI 文件的图片加载语义，风险远大于收益；P1-4a 只做一条竖切，
// 因此把「取图 + 上报相位」收成一个 expect，两侧各用自己的栈，壳（shimmer / 失败兜底 / 尺寸）
// 完全共享。
//
// 实现：
// - shared/src/androidMain/.../PlatformRemoteImage.android.kt   —— Coil 2（与迁走前 AppImage 逐字同构）
// - shared/src/desktopMain/.../PlatformRemoteImage.desktop.kt   —— Coil 3（与 P0 桌面壳同一套栈）

package com.gigi.tcg.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale

/** 取图相位：壳据此决定画 shimmer / 静态底 / 失败图标 */
enum class RemoteImagePhase { Loading, Success, Error }

/**
 * 把 [model]（URL 字符串 / ImageRequest）铺满当前区域，并通过 [onPhase] 上报相位。
 * 🔴 实现必须**无条件**绘制 image：Coil 的 SizeResolver 会在真正绘制前挂起等正尺寸，
 * 若等 Success 才绘制，请求与绘制互相死锁，永远停在 Loading（迁走前 AppImage 的注释同此）。
 */
@Composable
expect fun PlatformRemoteImage(
    model: Any?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    crossfade: Boolean,
    onPhase: (RemoteImagePhase) -> Unit,
)
