// 自适应布局的纯口径（P2-6）：列数计算与宽窗内容宽都放在这里，页面只负责把实测宽度喂进来。
//
// 为什么是纯函数：Compose 里 `BoxWithConstraints` 拿到的 maxWidth 是 Dp，列数规则若要证明
// 「360dp 手机列数不变、宽窗递增且有上限」，最省事、也最可测的办法就是把它写成
// (可用宽, 最小格宽, 间距, 上限) -> 列数 的纯函数，单测逐档覆盖 360/600/960/1280/1920。
package com.gigi.tcg.ui.layout

/** 宽窗内容列的最大宽（dp）：超过它就不再拉宽，改为居中留白（背景仍铺满整窗）。 */
const val DESKTOP_CONTENT_MAX_WIDTH_DP: Float = 1200f

/**
 * 按可用宽算网格列数。
 *
 * 规则：n 列刚好塞进 `n * minItem + (n - 1) * gap <= availableWidth`，
 * 即 `n = floor((availableWidth + gap) / (minItem + gap))`；再夹到 `[1, maxColumns]`。
 *
 * @param availableWidthDp 内容区可用宽（**已扣掉网格自身左右 contentPadding**）
 * @param minItemWidthDp 单格可接受的最小宽（由「手机上的现列数」反推，见各调用点常量）
 * @param gapDp 格间距（0 合法）
 * @param maxColumns 列数上限（≥1）
 */
fun adaptiveColumns(
    availableWidthDp: Float,
    minItemWidthDp: Float,
    gapDp: Float,
    maxColumns: Int,
): Int {
    val cap = maxColumns.coerceAtLeast(1)
    // 宽度没量出来（NaN / 0 / 负值：首帧或约束未定）时先按 1 列，等下一帧实测再改
    if (!availableWidthDp.isFinite() || availableWidthDp <= 0f) return 1
    // 最小格宽非法 ⇒ 没有分母，直接给上限（这是调用点常量写错，不该静默退化成 1 列）
    if (!minItemWidthDp.isFinite() || minItemWidthDp <= 0f) return cap
    val gap = if (gapDp.isFinite() && gapDp > 0f) gapDp else 0f
    val fit = ((availableWidthDp + gap) / (minItemWidthDp + gap)).toInt()
    return fit.coerceIn(1, cap)
}

/**
 * 桌面卡面宽上限（D8 拍板值，单位 dp）：宽窗下卡面到此为止，网格增列而不是把卡片拉宽；
 * 手机宽度下单元格本来就小于该值，不会触顶。需要目视复审微调时，只改这一个常量。
 */
const val DESKTOP_CARD_MAX_WIDTH_DP: Float = 160f

/**
 * 卡面网格列数（S4）：在「单项宽先夹到 [minItemWidthDp, maxItemWidthDp]」的前提下，求最大可行列数。
 *
 * 算术：
 * - n 列塞下 ⇔ 每张未收缩的宽度 `(W - (n-1)·g)/n ≥ minItemWidthDp`，
 *   解得 `n ≤ floor((W + g) / (minItemWidthDp + g))`；
 * - 渲染层用 `widthIn(max = maxItemWidthDp)` 把卡片夹在上限内（宽窗卡片不超过 [maxItemWidthDp]），
 *   多余宽度以格间距 / 居中留白吸收，不回拉卡片；
 * - 结果夹到 `[1, maxColumns]`：窄窗（≤最小项宽）退 1 列，宽窗受 [maxColumns] 封顶。
 *
 * @param availableWidthDp 内容区可用宽（已扣网格自身左右 contentPadding）
 * @param minItemWidthDp 单格可接受的最小宽（低于它视为溢出，必须减列）
 * @param maxItemWidthDp 单格视觉宽上限（桌面卡面宽上限，见 [DESKTOP_CARD_MAX_WIDTH_DP]）
 * @param gapDp 格间距（0 / 负值按 0 处理）
 * @param maxColumns 列数上限（≤0 按 1 处理）
 */
fun cardColumns(
    availableWidthDp: Float,
    minItemWidthDp: Float,
    maxItemWidthDp: Float,
    gapDp: Float,
    maxColumns: Int,
): Int {
    val cap = maxColumns.coerceAtLeast(1)
    if (!availableWidthDp.isFinite() || availableWidthDp <= 0f) return 1
    if (!minItemWidthDp.isFinite() || minItemWidthDp <= 0f) return cap
    val gap = if (gapDp.isFinite() && gapDp > 0f) gapDp else 0f
    // 上限宽（maxItemWidthDp）只做渲染层夹取依据；列数由「卡片收缩到最小宽仍不溢出」的边界决定
    val fit = ((availableWidthDp + gap) / (minItemWidthDp + gap)).toInt()
    return fit.coerceIn(1, cap)
}

/**
 * 给定 [columns] 列时单格实际宽度（dp），已夹到 [minItemWidthDp, maxItemWidthDp]。
 * 供「显式 Modifier.width(...)」的定宽格做宽度预算；与 [cardColumns] 同一套算术。
 */
fun cardItemWidthDp(
    availableWidthDp: Float,
    columns: Int,
    minItemWidthDp: Float,
    maxItemWidthDp: Float,
    gapDp: Float,
): Float {
    val cols = columns.coerceAtLeast(1)
    val maxW = if (maxItemWidthDp.isFinite() && maxItemWidthDp > 0f) maxItemWidthDp else minItemWidthDp
    val gap = if (gapDp.isFinite() && gapDp > 0f) gapDp else 0f
    if (!availableWidthDp.isFinite() || availableWidthDp <= 0f) return minItemWidthDp.coerceAtMost(maxW)
    val raw = (availableWidthDp - (cols - 1) * gap) / cols
    return raw.coerceIn(minItemWidthDp, maxW)
}
