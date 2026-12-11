// P1-3b：二维码位图编码的平台契约（LoginViewModel 迁入 :shared 后必须两端各给实现）。
//
// 为什么不是普通函数：Android 侧必须产出 android.graphics.Bitmap（asImageBitmap 包装，
// 历史实现逐字未动），桌面侧没有 android 图形栈，只能用 Skia 画点。
// 两端产物都是 Compose 的 ImageBitmap ⇒ 状态机与 UI 无需分叉。
//
// 实现：androidMain/QrBitmap.android.kt（Bitmap.createBitmap）、
//       desktopMain/QrBitmap.desktop.kt（Skia Surface 逐模块画矩形）。

package com.gigi.tcg.ui.login

import androidx.compose.ui.graphics.ImageBitmap

/** ZXing 编码：URL → BitMatrix → ImageBitmap（黑白，整数模块渲染） */
expect fun encodeQrBitmap(text: String, size: Int = 560): ImageBitmap
