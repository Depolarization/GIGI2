// 桌面没有系统返回键/返回手势：返回动作由主壳顶栏的返回箭头负责，
// 这里的 BackHandler 只为保持共享代码同形而存在（no-op）。
package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // no-op
}
