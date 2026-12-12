package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * 抽屉顶边圆角：跟着 sheet 的拖动偏移连续变化（展开 0dp ↔ 收起到 peek 为 [cornerRadius]），
 * 不再按 targetValue 瞬间切换，拖动/回弹时圆角是「长出来 / 收回去」而不是硬切。
 *
 * 关键点：偏移在 [createOutline]（draw 阶段）里读，命中 Compose 的 draw 期快照读，
 * 拖动时只触发重绘、不触发重组，所以可以逐帧跟手而不会把整页重组拖进来。
 */
@OptIn(ExperimentalMaterial3Api::class)
internal class DeckSheetShape(
    private val sheetState: SheetState,
    private val containerHeightPx: Float,
    private val peekHeightPx: Float,
    private val cornerRadius: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val bounds = Rect(0f, 0f, size.width, size.height)
        // 锚点：Expanded 时 sheet 顶边贴容器顶，PartiallyExpanded 时只露出 peek 高度
        val peekTop = containerHeightPx - peekHeightPx
        val expandedTop = (containerHeightPx - size.height).coerceAtLeast(0f)
        val span = peekTop - expandedTop
        if (span <= 1f) return Outline.Rectangle(bounds)
        // 锚点未就绪（首帧）时按收起态画，避免 requireOffset 抛异常打断绘制
        val offset = runCatching { sheetState.requireOffset() }.getOrDefault(peekTop)
        val progress = ((offset - expandedTop) / span).coerceIn(0f, 1f)
        val radius = with(density) { cornerRadius.toPx() } * progress
        if (radius < 0.5f) return Outline.Rectangle(bounds)
        return Outline.Rounded(
            RoundRect(
                rect = bounds,
                topLeft = CornerRadius(radius),
                topRight = CornerRadius(radius),
            ),
        )
    }
}
