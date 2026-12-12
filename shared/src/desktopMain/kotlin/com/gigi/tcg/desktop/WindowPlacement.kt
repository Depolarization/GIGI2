// P2-7：窗口尺寸计算（纯函数，可在 desktopTest 里直接算表）。
//
// 背景：CMP 1.8.2 里 WindowState 的 dp 值 roundToInt() 之后被**直接当成 AWT 单位**用，
// 所以高 DPI 下「工作区变小、dp 不变」——这段逻辑唯一要保证的是：
//   1) 不超出工作区（否则标题栏/按钮跑到屏幕外）；
//   2) 不小于最小尺寸 960×640（除非工作区本身就比它小，那就缩到工作区，仍然不越界）。
package com.gigi.tcg.desktop

data class WindowSize(val width: Int, val height: Int)

const val DEFAULT_WINDOW_WIDTH = 1280
const val DEFAULT_WINDOW_HEIGHT = 800
const val MIN_WINDOW_WIDTH = 960
const val MIN_WINDOW_HEIGHT = 640
const val WINDOW_WORK_AREA_FACTOR = 0.9f

/**
 * @param workWidth / [workHeight] `GraphicsEnvironment.maximumWindowBounds`（AWT 单位，高 DPI 下已是缩放后的值）
 * @param factor 工作区占比（0.9 = 留一圈边，不顶满屏）
 */
fun clampWindowSize(
    workWidth: Int,
    workHeight: Int,
    defaultWidth: Int = DEFAULT_WINDOW_WIDTH,
    defaultHeight: Int = DEFAULT_WINDOW_HEIGHT,
    factor: Float = WINDOW_WORK_AREA_FACTOR,
    minWidth: Int = MIN_WINDOW_WIDTH,
    minHeight: Int = MIN_WINDOW_HEIGHT,
): WindowSize {
    // 工作区拿不到（0/负数）就退回默认尺寸，绝不让 WindowState 变成 0 或负数
    if (workWidth <= 0 || workHeight <= 0) return WindowSize(defaultWidth, defaultHeight)
    val f = if (factor.isFinite() && factor > 0f) factor else WINDOW_WORK_AREA_FACTOR
    val width = clampOneAxis(work = workWidth, want = defaultWidth, factor = f, min = minWidth)
    val height = clampOneAxis(work = workHeight, want = defaultHeight, factor = f, min = minHeight)
    return WindowSize(width, height)
}

private fun clampOneAxis(work: Int, want: Int, factor: Float, min: Int): Int {
    val capped = (work * factor).toInt().coerceAtLeast(1)
    val chosen = minOf(want, capped)
    // 小于最小尺寸时顶到最小，但最小值本身也不能超过工作区
    val floored = if (chosen < min) minOf(min, work) else chosen
    return floored.coerceIn(1, work)
}
