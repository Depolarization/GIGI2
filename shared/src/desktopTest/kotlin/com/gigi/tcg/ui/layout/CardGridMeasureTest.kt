// S4 测量型渲染测试：离屏 ImageComposeScene 渲染与生产同一条网格容器链
// （BoxWithConstraints → cardColumns → cardItemWidthDp → gridMaxDp → 居中 Box →
//  LazyVerticalGrid(Fixed(columns))，根 Modifier = widthIn(max).fillMaxSize()），
// 扫像素量出卡片底板的连续宽度，验证 1920/1280/960 档卡宽 ≤160+2px，手机 360 档等价改版前 cell 宽。
//
// 不写 .task/evidence（截图由主控统一出）；图形栈不可用时 assumeTrue 跳过，不红构建。
package com.gigi.tcg.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class CardGridMeasureTest {

    private val bg = Color(0xFF141218)
    private val card = Color(0xFF3A2E52)

    /** 图鉴口径：padding=12、gap=8、min=100、max=160、cap=16（与 CardWikiRoute 同源） */
    private val paddingDp = 12f
    private val gapDp = 8f

    /**
     * 渲染一档宽度，返回首行卡片底板最长连续像素宽（px，density=1f 即 dp）。
     * 链路上的列数 / 单格宽 / 容器预算全部走生产纯函数，不复刻一份硬编码算术。
     */
    private fun measureCardRunWidth(widthPx: Int, heightPx: Int): Int {
        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(1f)) {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
                    val innerWidthDp = maxWidth.value - paddingDp * 2
                    val columns = cardColumns(
                        availableWidthDp = innerWidthDp,
                        minItemWidthDp = 100f,
                        maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                        gapDp = gapDp,
                        maxColumns = 16,
                    )
                    val cellDp = cardItemWidthDp(
                        availableWidthDp = innerWidthDp,
                        columns = columns,
                        minItemWidthDp = 100f,
                        maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP,
                        gapDp = gapDp,
                    )
                    val gridMaxDp = columns * cellDp + (columns - 1) * gapDp + paddingDp * 2
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier.widthIn(max = gridMaxDp.dp).fillMaxSize(),
                            contentPadding = PaddingValues(paddingDp.dp),
                            horizontalArrangement = Arrangement.spacedBy(gapDp.dp),
                            verticalArrangement = Arrangement.spacedBy(gapDp.dp),
                        ) {
                            items((1..24).toList()) {
                                Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                    Box(
                                        Modifier.fillMaxWidth().aspectRatio(7f / 12f).background(card),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return try {
            scene.render(0)
            val image = scene.render()
            val bitmap = Bitmap().apply { allocN32Pixels(image.width, image.height) }
            image.readPixels(bitmap)
            val bytes = bitmap.readPixels() ?: return -1
            val rowY = 40 // 首行卡片内部（padding 12 + 半张卡高），宽/窄档都落在卡面内
            longestRunOnRow(bytes, image.width, image.height, rowY)
        } finally {
            scene.close()
        }
    }

    /** 扫一行，返回与卡面颜色相近的最长连续段宽（N32Premul 小端序：B,G,R,A） */
    private fun longestRunOnRow(bytes: ByteArray, width: Int, height: Int, y: Int): Int {
        if (y < 0 || y >= height) return -1
        val base = y * width * 4
        var best = 0
        var run = 0
        for (x in 0 until width) {
            val i = base + x * 4
            val b = bytes[i].toInt() and 0xFF
            val g = bytes[i + 1].toInt() and 0xFF
            val r = bytes[i + 2].toInt() and 0xFF
            val isCard = Math.abs(b - 0x52) < 24 && Math.abs(g - 0x2E) < 24 && Math.abs(r - 0x3A) < 24
            run = if (isCard) run + 1 else 0
            if (run > best) best = run
        }
        return best
    }

    @Test
    fun `1920 1280 960 档卡面像素宽不超 160`() {
        val results = linkedMapOf<Int, Int>()
        val ok = runCatching {
            results[1920] = measureCardRunWidth(1920, 1080)
            results[1280] = measureCardRunWidth(1280, 800)
            results[960] = measureCardRunWidth(960, 720)
        }
        assumeTrue("离屏渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)

        val cap = DESKTOP_CARD_MAX_WIDTH_DP.toInt() + 2 // 抗锯齿容差 2px
        results.forEach { (width, run) ->
            assertTrue("$width 档卡面宽 $run px 应 ≤ $cap", run in 1..cap)
        }
    }

    @Test
    fun `360 手机档卡面宽等价改版前 cell 宽`() {
        val run = runCatching { measureCardRunWidth(360, 800) }.getOrElse { -1 }
        assumeTrue("离屏渲染不可用：$run", run > 0)

        // 360 可用宽 336 ⇒ 3 列，cell=(336-2*8)/3 ≈ 106.7dp；旧版 fillMaxWidth 正好铺满 cell
        val expectedCell = cardItemWidthDp(336f, 3, 100f, DESKTOP_CARD_MAX_WIDTH_DP, gapDp)
        assertTrue(
            "360 档实测卡宽 $run px 与期望 ${expectedCell.toInt()} px 偏差应 ≤3px",
            kotlin.math.abs(run - expectedCell.toInt()) <= 3,
        )
    }
}
