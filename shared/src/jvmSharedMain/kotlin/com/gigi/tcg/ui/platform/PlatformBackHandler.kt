// P1-4c：返回键/返回手势的平台入口。页面（如组牌器）原先直接 `androidx.activity.compose.BackHandler`，
// 迁进 :shared 后各平台给实现：Android = activity-compose 的 BackHandler（真返回键/手势），
// 桌面 = 无系统返回键 ⇒ no-op（Escape 键不在本轮范围）。
package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
