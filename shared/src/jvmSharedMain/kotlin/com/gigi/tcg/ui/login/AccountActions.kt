// P1-4b：「我的」页要读账号动作（切换/添加/登出），这组 CompositionLocal 从 app 的 AppGate.kt
// 抽到 :shared（同包同名，app / NavHost 调用点零改动）；provide 仍在 app 的 AppGate。

package com.gigi.tcg.ui.login

import androidx.compose.runtime.compositionLocalOf

/** 退出登录回调：清密文 + 删 Keystore 别名 + 内存会话重置（设计红线 4） */
val LocalLogout = compositionLocalOf<() -> Unit> { {} }

data class AccountActions(
    val switchAccount: (String) -> Unit,
    val addAccount: () -> Unit,
    val logout: () -> Unit,
)

val LocalAccountActions = compositionLocalOf<AccountActions> {
    AccountActions({}, {}, {})
}
