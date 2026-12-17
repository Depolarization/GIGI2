package com.gigi.tcg.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

/**
 * 全工程统一网络图组件：自带 shimmer 占位、失败兜底、成功图 crossfade。
 * 尺寸/形状由调用方的 modifier 决定（如 .size(40.dp).clip(CircleShape)），本组件只负责铺满该区域。
 * [shimmer] = false 时占位改为静态底色：卡池这种「一屏几十张、换序时整批重建」的列表里，
 * 每个占位各跑一条无限动画在 60Hz 上并不划算，静态底色同样能表达「图还没到」。
 *
 * P1-4a 迁入 commonMain：取图本体下沉到 [PlatformRemoteImage]（Android=Coil 2，桌面=Coil 3），
 * 占位/兜底/相位切换两侧共享。
 */
@Composable
fun AppImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    crossfade: Boolean = true,
    shimmer: Boolean = true,
) {
    // 换 model（如复用到同一槽位的下一张卡）视为新的一轮加载，先回到 Loading 再让平台侧上报
    var phase by remember(model) { mutableStateOf(RemoteImagePhase.Loading) }

    Box(modifier) {
        // 🔴 key(model) 必须包住平台取图：换 model 时连同 painter/跨淡一起重建，平台侧重新从
        // Loading 上报到 Success。否则 AppImage 自己已把 phase 重置回 Loading，而平台侧新图命中
        // 内存/磁盘缓存时可能不再发出 Success（Success→Success 被状态流合并），相位永远卡在
        // Loading，shimmer 无限循环盖在已加载的卡面上，整屏卡面持续闪烁。
        key(model) {
            // 平台侧实现必须无条件绘制，理由见 PlatformRemoteImage 的注释（SizeResolver 死锁）
            PlatformRemoteImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                crossfade = crossfade,
                onPhase = { phase = it },
            )
        }
        when (phase) {
            RemoteImagePhase.Success -> Unit
            RemoteImagePhase.Error -> LoadFailurePlaceholder()
            RemoteImagePhase.Loading -> if (shimmer) ShimmerPlaceholder() else StaticPlaceholder()
        }
    }
}

/** 无动画占位：surfaceVariant 底色，和 shimmer 的基底同色，切换时不会跳色 */
@Composable
private fun StaticPlaceholder() {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** 加载中：surfaceVariant 底色上一条 onSurface 低透明亮带横向扫过，暗/亮两主题下均与底色形成反差，无第三方依赖 */
@Composable
private fun ShimmerPlaceholder() {
    val base = MaterialTheme.colorScheme.surfaceVariant
    // 亮带必须与底色合成成不透明色：若直接把 alpha=0.07 的 onSurface 放进渐变，刷子本身在
    // 亮带处只有 7% 不透明度，底下的卡图会透出来，加载时整张卡面像在闪烁。
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f).compositeOver(base)

    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer-progress",
    )

    var width by remember { mutableFloatStateOf(0f) }
    // 亮带宽约一个自身宽度，中心从画布左外侧扫到右外侧；宽度未知时先落纯底色，避免 1px 退化的贴边渐变
    val band = width.coerceAtLeast(1f)
    val center = band * (progress * 3f - 1f)

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size: IntSize -> width = size.width.toFloat() }
            .background(
                if (width > 0f) {
                    Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(center - band, 0f),
                        end = Offset(center + band, 0f),
                    )
                } else {
                    SolidColor(base)
                }
            ),
    )
}

/** 加载失败：surface 底色 + 居中内置图标 */
@Composable
private fun LoadFailurePlaceholder() {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.BrokenImage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
