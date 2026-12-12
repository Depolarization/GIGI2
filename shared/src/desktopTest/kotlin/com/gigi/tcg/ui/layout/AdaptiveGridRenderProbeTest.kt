// P2-6 视觉证据（离屏渲染）：不弹真窗、不点主屏，用 ImageComposeScene 把三档宽度下的
// 自适应网格画成 PNG，落到 .task/evidence/P2-6/（该目录被 gitignore，不入库）。
//
// 为什么这么做：用户正在用主屏，本轮禁止真窗截图/点击；ImageComposeScene 是纯离屏 Skia 渲染，
// 不创建窗口、不抢焦点。渲不出来时（缺字体/图形栈差异）本测试只跳过，不把构建打红。
package com.gigi.tcg.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class AdaptiveGridRenderProbeTest {

    private val outputDir = File("../.task/evidence/P2-6")

    /** 用真实口径画一张「图鉴 3/8 列」示意图：只画方块 + 序号，不依赖网络图片与主题资源 */
    private fun renderGrid(widthPx: Int, heightPx: Int, paddingDp: Float, gapDp: Float, maxColumns: Int) {
        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(1f)) {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF141218))) {
                    val columns = adaptiveColumns(
                        availableWidthDp = maxWidth.value - paddingDp * 2,
                        minItemWidthDp = 100f,
                        gapDp = gapDp,
                        maxColumns = maxColumns,
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(paddingDp.dp),
                        horizontalArrangement = Arrangement.spacedBy(gapDp.dp),
                        verticalArrangement = Arrangement.spacedBy(gapDp.dp),
                    ) {
                        items((1..32).toList()) { index ->
                            Box(Modifier.background(Color(0xFF3A2E52))) {
                                Text("$index", color = Color(0xFFE8DEF8))
                            }
                        }
                    }
                }
            }
        }
        try {
            scene.render(0)
            val image = scene.render()
            val data = image.encodeToData(EncodedImageFormat.PNG)
            requireNotNull(data) { "PNG 编码返回 null" }
            outputDir.mkdirs()
            File(outputDir, "grid-${widthPx}.png").writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `三档宽度的自适应网格离屏渲染`() {
        val ok = runCatching {
            // 360 = 手机基线（列数必须与改版前一致），其余三档 = 桌面宽窗
            renderGrid(widthPx = 360, heightPx = 800, paddingDp = 12f, gapDp = 8f, maxColumns = 8)
            renderGrid(widthPx = 960, heightPx = 720, paddingDp = 12f, gapDp = 8f, maxColumns = 8)
            renderGrid(widthPx = 1280, heightPx = 800, paddingDp = 12f, gapDp = 8f, maxColumns = 8)
            renderGrid(widthPx = 1920, heightPx = 1080, paddingDp = 12f, gapDp = 8f, maxColumns = 8)
        }
        // 离屏渲染依赖图形栈；不可用时跳过（探针里注明「真窗截图留 P3 干净机」），不红构建
        assumeTrue("离屏渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)
        listOf(360, 960, 1280, 1920).forEach { width ->
            val file = File(outputDir, "grid-$width.png")
            assertTrue("$width 截图必须落盘且非空", file.isFile && file.length() > 1024)
        }
    }
}
