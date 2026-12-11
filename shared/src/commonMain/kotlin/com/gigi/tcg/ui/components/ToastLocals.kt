// 提示条（toast/snackbar）的局部入口声明（P1-4a 自 :app 的 ui/components/GigiToast.kt 抽出）。
// 只抽这两个 CompositionLocal：宿主 UI（ToastController / GigiToastHost）仍留在 :app，
// 但页面层（含已迁入 :shared 的 Rank 等）必须能拿到 provider 入口，否则跨模块就断了。
package com.gigi.tcg.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf

/** 页面内取用 `show(text)` 的局部入口，默认 no-op，由 ToastHost 宿主侧 provide */
val LocalToast = compositionLocalOf<(String) -> Unit> { {} }

/**
 * 页面内取用「带 action 的提示」的局部入口，默认 no-op。
 * 签名含 [SnackbarDuration]：保存类提示按需给 Long（够读文案 + 伸手点），
 * 卡组分享这类「快速连续操作」的提示给 Short，避免挡住下一条。
 *
 * defaultFactory 写成具名常量而不是内联 `{ _, _, _, _ -> }`：
 * 内联 lambda 的参数需要从外层函数类型反推，而 `suspend () -> Unit`
 * 作为嵌套函数类型在这种上下文里没有推断锚点（Kotlin 2.1 会报
 * "Cannot infer type for this parameter"），具名常量则直接给出精确类型。
 */
private val EmptyToastAction: (String, String, SnackbarDuration, suspend () -> Unit) -> Unit =
    { _, _, _, _ -> }

val LocalToastAction: ProvidableCompositionLocal<(String, String, SnackbarDuration, suspend () -> Unit) -> Unit> =
    compositionLocalOf { EmptyToastAction }
