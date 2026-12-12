// 桌面侧取图：Coil 3（shared desktopMain 已引 coil3 coil-compose 3.2.0 + coil-network-okhttp，
// 与 P0 桌面壳同一套栈；ImageLoader 的单例工厂由壳根 DesktopAppRoot 的 setSingletonImageLoaderFactory 装好）。
// coil3 的 AsyncImage 本身就无条件绘制、State 由内部 LaunchedEffect 推进，等价于 Android 侧那条
// 「先绘制再叠占位」的约束，故这里直接用它 + onState 上报相位。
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
    // 🔴 crossfade 在桌面侧暂不接线：coil3 的 crossfade 要经 ImageRequest.Builder 构造请求，
    // 而 P0 桌面壳用的是 model 直传路径。P1-4a 只验证跨模块可编译可运行，保留参数以对齐签名。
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
