// P2-7：窗口尺寸计算。四档 DPI 等效工作区（100/125/150/200% 下的 1920×1080 屏）逐一核：
// 不越界、且不小于 960×640（工作区比它还小时缩到工作区，仍然不越界）。
package com.gigi.tcg.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowPlacementTest {

    private data class Case(val label: String, val workW: Int, val workH: Int)

    private val dpiCases = listOf(
        Case("100% 1920x1080", 1920, 1080),
        Case("125% 1536x864", 1536, 864),
        Case("150% 1280x720", 1280, 720),
        Case("200%  960x540", 960, 540),
    )

    @Test
    fun `never exceeds work area`() {
        dpiCases.forEach { case ->
            val size = clampWindowSize(case.workW, case.workH)
            assertTrue(
                "${case.label}: ${size.width}x${size.height} 超出工作区 ${case.workW}x${case.workH}",
                size.width <= case.workW && size.height <= case.workH,
            )
        }
    }

    @Test
    fun `keeps minimum 960x640 when work area allows`() {
        // 100% / 125% / 150% 的工作区都够放 960×640
        listOf(
            Case("100%", 1920, 1080),
            Case("125%", 1536, 864),
            Case("150%", 1280, 720),
        ).forEach { case ->
            val size = clampWindowSize(case.workW, case.workH)
            assertTrue(
                "${case.label}: 不应小于 960x640，实际 ${size.width}x${size.height}",
                size.width >= MIN_WINDOW_WIDTH && size.height >= MIN_WINDOW_HEIGHT,
            )
        }
    }

    @Test
    fun `200 percent shrinks to work area instead of overflowing`() {
        val size = clampWindowSize(960, 540)
        assertEquals(960, size.width)
        assertEquals(540, size.height)
    }

    @Test
    fun `default size used when work area is large`() {
        assertEquals(WindowSize(DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT), clampWindowSize(1920, 1080))
        assertEquals(WindowSize(DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT), clampWindowSize(2560, 1440))
    }

    @Test
    fun `width and height are capped by factor`() {
        // 1536*0.9=1382 > 1280（宽取默认）；864*0.9=777 < 800（高被裁）
        assertEquals(WindowSize(1280, 777), clampWindowSize(1536, 864))
        // 1280*0.9=1152、720*0.9=648
        assertEquals(WindowSize(1152, 648), clampWindowSize(1280, 720))
    }

    @Test
    fun `invalid work area falls back to defaults`() {
        assertEquals(WindowSize(DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT), clampWindowSize(0, 0))
        assertEquals(WindowSize(DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT), clampWindowSize(-800, -600))
    }

    @Test
    fun `tiny work area still returns positive size`() {
        val size = clampWindowSize(320, 200)
        assertTrue("最小屏也必须给出正尺寸，实际 ${size.width}x${size.height}", size.width > 0 && size.height > 0)
        assertTrue(size.width <= 320 && size.height <= 200)
    }

    @Test
    fun `invalid factor falls back to 0_9`() {
        assertEquals(clampWindowSize(1536, 864), clampWindowSize(1536, 864, factor = 0f))
        assertEquals(clampWindowSize(1536, 864), clampWindowSize(1536, 864, factor = Float.NaN))
    }

    @Test
    fun `custom minimum is respected`() {
        val size = clampWindowSize(1920, 1080, minWidth = 1400, minHeight = 900)
        assertEquals(WindowSize(1400, 900), size)
    }
}
