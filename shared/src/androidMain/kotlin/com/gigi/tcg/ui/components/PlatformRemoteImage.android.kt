// Android 侧取图（P2-3：Coil 2 → Coil 3）。与迁走前 AppImage 的实现**逐字同构**
// （rememberAsyncImagePainter + 无条件 Image 绘制），只把 painter.state 翻成壳认识的 RemoteImagePhase。
//
// 🔴 绘制顺序是既有结论，勿"顺手优化"：那个 Image 组件调用必须**无条件**先画，
// 相位判断放在它之后。原因是 coil 的 drawSize 只在 onDraw 中更新，而默认 SizeResolver
// 会挂起等待正尺寸——若等 Success 才绘制，请求与绘制互相死锁，图片永远停在 shimmer
// （AppImageDrawOrderTest 对本文件做文本断言，锁的就是这条）。
//
// GIF：由 :app 的 GigiApp（SingletonImageLoader.Factory）注册 coil3.gif.GifDecoder，
// 本文件只交出 model，动图与静态图同一条链路。
package com.gigi.tcg.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade

@Composable
actual fun PlatformRemoteImage(
    model: Any?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    crossfade: Boolean,
    onPhase: (RemoteImagePhase) -> Unit,
) {
    // P2-3：coil3 用 LocalPlatformContext（原 LocalContext.current 是 coil2 的写法）
    val context = LocalPlatformContext.current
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

    // 相位上报（占位叠加由共享壳负责）；只读 state，不再绘制。
    // 🔴 coil3 的 painter.state 是 StateFlow（coil2 是 State）：必须 collectAsState 后才可读。
    val state by painter.state.collectAsState()
    val phase = when (state) {
        is AsyncImagePainter.State.Success -> RemoteImagePhase.Success
        is AsyncImagePainter.State.Error -> RemoteImagePhase.Error
        else -> RemoteImagePhase.Loading
    }
    // 每次重组都同步一次当前相位（SideEffect 在提交后执行，安全写入调用方状态）。
    // 不用只监听相位变化的一次性 effect：同相位不重发时调用方被重置的 Loading 会永远收不到 Success。
    SideEffect { onPhase(phase) }
}
