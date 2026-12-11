// Android 侧取图：与 P1-4a 迁走前 AppImage 的实现**逐字同构**（Coil 2 + rememberAsyncImagePainter +
// 无条件 Image 绘制），只把 painter.state 翻成壳认识的 RemoteImagePhase。
//
// 🔴 绘制顺序是既有结论，勿"顺手优化"：那个 Image 组件调用必须**无条件**先画，
// 相位判断放在它之后。原因是 coil 的 drawSize 只在 onDraw 中更新，而默认 SizeResolver
// 会挂起等待正尺寸——若等 Success 才绘制，请求与绘制互相死锁，图片永远停在 shimmer
// （AppImageDrawOrderTest 对本文件做文本断言，锁的就是这条）。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest

@Composable
actual fun PlatformRemoteImage(
    model: Any?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    crossfade: Boolean,
    onPhase: (RemoteImagePhase) -> Unit,
) {
    val context = LocalContext.current
    val request = remember(model, context, crossfade) {
        ImageRequest.Builder(context)
            .data(model)
            .apply { if (crossfade) crossfade(300) }
            .build()
    }
    val painter = rememberAsyncImagePainter(request)

    Image(
        painter = painter,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
    )

    // 相位上报（占位叠加由共享壳负责）；只读 state，不再绘制
    val phase = when (painter.state) {
        is AsyncImagePainter.State.Success -> RemoteImagePhase.Success
        is AsyncImagePainter.State.Error -> RemoteImagePhase.Error
        else -> RemoteImagePhase.Loading
    }
    LaunchedEffect(phase) { onPhase(phase) }
}
