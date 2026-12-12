// 桌面侧取图（P2-3：静态图统一走 Coil 3，GIF 因 coil-gif 无 JVM 产物走 Skia）。
//
// 单栈边界：
// - 静态图：coil3 AsyncImage（与 Android 同一套 KMP 栈、同一 SingletonImageLoader 工厂），
//   State 由内部 LaunchedEffect 推进，等价于 Android 侧「先绘制再叠占位」的约束。
// - 动图：`isAnimatedImageUrl(model)` 为真时交给 [SkiaAnimatedGif]（Skia Codec 逐帧解码），
//   相位由它自报，HTTP 复用壳根的同一个 OkHttpClient（[LocalDesktopHttp]）。
//   ⚠️ 这不是第二套静态图实现：GIF 只有这一处，且 coil-gif 在 Maven Central 无 jvm variant
//   （3.2.0/3.3.0/3.5.0/3.6.0/3.7.0 逐个核过 .module，见 .task/progress/P2-3.md）。
package com.gigi.tcg.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

@Composable
actual fun PlatformRemoteImage(
    model: Any?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    crossfade: Boolean,
    onPhase: (RemoteImagePhase) -> Unit,
) {
    if (isAnimatedImageUrl(model)) {
        SkiaAnimatedGif(
            url = model as String,
            http = LocalDesktopHttp.current,
            modifier = modifier,
            contentScale = contentScale,
            onPhase = onPhase,
        )
        return
    }
    // 🔴 crossfade 在桌面侧暂不接线（coil3 的 crossfade 要经 ImageRequest.Builder 构造请求，
    // 桌面壳走 model 直传路径）；参数保留以对齐签名。
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        onState = { state ->
            onPhase(
                when (state) {
                    is AsyncImagePainter.State.Success -> RemoteImagePhase.Success
                    is AsyncImagePainter.State.Error -> RemoteImagePhase.Error
                    else -> RemoteImagePhase.Loading
                }
            )
        },
    )
}
