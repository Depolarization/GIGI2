// P4 / S8：DPI 与窗型验证矩阵的「离屏部分」。
//
// 三张表都在纯函数层算，不需要窗口、不需要 Skia 之外的 UI：
//   ① 窗口尺寸表：clampWindowSize 在常见工作区下的输出（960×640 / 1280×720 / 1463×866 / 1920×1080 / 2560×1440）；
//   ② 列数表：adaptiveColumns 在 360/600/840/960/1280/1920 可用宽下的列数；
//   ③ 长图高度表：0 / 1 / 369 行的高度，校验「固定部分 515px + n×50」，并给出 32760px 上限对应的最大行数。
//
// 表同时落盘（供证据归档）：设置环境变量 `GIGI_P4_S8_OUT` 指向目标文件时写出；未设置则只做断言。

package com.gigi.tcg.export.stats

import com.gigi.tcg.desktop.WindowSize
import com.gigi.tcg.desktop.clampWindowSize
import com.gigi.tcg.ui.export.BANNER_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.BANNER_HEIGHT_PX
import com.gigi.tcg.ui.export.FOOTER_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.FOOTER_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.FOOTER_TOP_MARGIN_PX
import com.gigi.tcg.ui.export.HEADER_HEIGHT_PX
import com.gigi.tcg.ui.export.ROW_HEIGHT_PX
import com.gigi.tcg.ui.export.TABLE_BORDER_PX
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.computeHeaderBlockHeight
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class P4MatrixTest {

    // ===== ① 窗口尺寸表 =====

    @Test
    fun `窗口尺寸表 常见工作区都不越界且不小于最小尺寸`() {
        // 工作区宽高（AWT 单位，高 DPI 下已是缩放后的值）
        val workAreas = listOf(
            960 to 640,      // 最小窗本身（100% 缩放的 1280×800 笔记本裁剪后）
            1280 to 720,
            1463 to 866,     // 本机实测 1463×914 工作区（175% 缩放）
            1920 to 1080,
            2560 to 1440,
        )
        val rows = mutableListOf<String>()
        rows += "workArea\twindow\twithinWorkArea\tnotBelowMin"
        for ((w, h) in workAreas) {
            val size: WindowSize = clampWindowSize(w, h)
            assertTrue(size.width in 1..w, "宽越界：work=$w -> ${size.width}")
            assertTrue(size.height in 1..h, "高越界：work=$h -> ${size.height}")
            // 工作区够大时必须顶到最小尺寸以上，否则就是「窗口小到没法用」
            if (w >= 960) assertTrue(size.width >= 960, "宽小于最小尺寸：work=$w -> ${size.width}")
            if (h >= 640) assertTrue(size.height >= 640, "高小于最小尺寸：work=$h -> ${size.height}")
            rows += "$w×$h\t${size.width}×${size.height}\t${size.width <= w && size.height <= h}\t" +
                "${size.width >= minOf(960, w) && size.height >= minOf(640, h)}"
        }
        // 工作区取不到时退回默认 1280×800，绝不返回 0/负数
        val fallback = clampWindowSize(0, 0)
        assertEquals(WindowSize(1280, 800), fallback)
        rows += "0×0(取不到)\t1280×800\t-\t-"
        writeEvidence("窗口尺寸表", rows)
    }

    // ===== ② 列数表 =====

    @Test
    fun `列数表 360 到 2560 单调不减 卡宽不超 160dp`() {
        // 图鉴口径，与生产常量一致：最小格 100dp、卡宽上限 DESKTOP_CARD_MAX_WIDTH_DP(160)、间距 8dp、上限 16 列
        val widths = listOf(360f, 412f, 600f, 840f, 960f, 1280f, 1463f, 1920f, 2560f)
        val rows = mutableListOf<String>()
        rows += "availableWidthDp\tcolumns\tcardWidthDp\tnote(min=100,max=160,gap=8,cap=16)"
        var previous = 0
        for (w in widths) {
            val columns = cardColumns(w, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16)
            val cell = cardItemWidthDp(w, columns, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f)
            assertTrue(columns in 1..16, "列数越界：$w -> $columns")
            assertTrue(columns >= previous, "列数非单调：$w -> $columns < $previous")
            assertTrue(cell <= DESKTOP_CARD_MAX_WIDTH_DP + 0.01f, "卡宽超上限：$w -> $cell")
            previous = columns
            rows += "$w\t$columns\t${"%.1f".format(cell)}\t"
        }
        // 手机档（< 840dp）与改版前一致：360dp 图鉴仍 3 列
        assertEquals(3, cardColumns(360f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        // 桌面档按上限增列：1463→9、1920→12、2560 受 16 列封顶
        assertEquals(9, cardColumns(1439f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        assertEquals(12, cardColumns(1896f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        assertEquals(16, cardColumns(2536f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        // 极窄宽度退 1 列，不溢出
        assertEquals(1, cardColumns(80f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        assertEquals(1, cardColumns(0f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        writeEvidence("列数表", rows)
    }

    // ===== ③ 长图高度表 =====

    @Test
    fun `长图高度表 固定部分 515 加每行 50 且 32760 上限对应 644 行`() {
        // 固定部分 = 页眉块 + 标题带 + 标题带下间距 + 表格上下边框 + 表头行 + 页脚三段
        val headerBlock = computeHeaderBlockHeight(spec(rows = 0))
        val fixed = headerBlock + BANNER_HEIGHT_PX + BANNER_BOTTOM_MARGIN_PX +
            2 * TABLE_BORDER_PX + HEADER_HEIGHT_PX +
            FOOTER_TOP_MARGIN_PX + FOOTER_LINE_HEIGHT_PX + FOOTER_BOTTOM_MARGIN_PX
        assertEquals(240, headerBlock, "页眉块应仍为 240px（S1 未改 computeHeaderBlockHeight）")
        assertEquals(515, fixed, "长图固定部分应为 515px")

        val rows = mutableListOf<String>()
        rows += "rowCount\timageHeightPx\twithinBudget"
        for (n in listOf(0, 1, 369)) {
            val height = fixed + n * ROW_HEIGHT_PX
            assertEquals(515 + n * ROW_HEIGHT_PX, height)
            rows += "$n\t$height\t${height <= MAX_STATS_IMAGE_HEIGHT_PX}"
        }
        // 真账户样本锚定：369 行 = 18965px，与 real-action.png 一致
        assertEquals(18965, fixed + 369 * ROW_HEIGHT_PX)

        // 预算边界：可容纳的最大行数 = floor((32760 - 515) / 50) = 644
        val maxRows = (MAX_STATS_IMAGE_HEIGHT_PX - fixed) / ROW_HEIGHT_PX
        assertEquals(644, maxRows)
        rows += "maxRowsByBudget\t$maxRows\t占满 ${fixed + maxRows * ROW_HEIGHT_PX}px"
        // 644 行在预算内、645 行超预算且检查函数会抛可读错
        checkStatsRenderBudget(widthPx = 1080, heightPx = fixed + maxRows * ROW_HEIGHT_PX)
        val error = assertFailsWith<java.io.IOException> {
            checkStatsRenderBudget(widthPx = 1080, heightPx = fixed + (maxRows + 1) * ROW_HEIGHT_PX)
        }
        assertTrue(error.message.orEmpty().contains("32760"), "错误文案应带上限数值：${error.message}")
        writeEvidence("长图高度表", rows)
    }

    // ===== 工具 =====

    private fun spec(rows: Int): TableSpec = TableSpec(
        title = "角色牌数据",
        nickname = "Oscuro - 261958214",
        levelText = "牌手等级 10",
        badges = listOf("角色牌 146/148", "行动牌 947/953"),
        columns = emptyList(),
        rows = List(rows) { emptyList() },
        exportDateText = "2026-12-12",
    )

    /** 证据落盘：仅当设置了 `GIGI_P4_S8_OUT` 时写出，未设置时不影响测试结果 */
    private fun writeEvidence(section: String, lines: List<String>) {
        val out = System.getenv("GIGI_P4_S8_OUT")?.takeIf { it.isNotBlank() } ?: return
        val path: Path = Paths.get(out)
        runCatching {
            path.parent?.let { Files.createDirectories(it) }
            val first = FILE_INITIALIZED.compareAndSet(false, true)
            if (first) {
                Files.writeString(
                    path,
                    "# P4/S8 离屏矩阵（由 :shared:desktopTest 的 P4MatrixTest 生成）\n",
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                )
            }
            Files.writeString(
                path,
                "\n## $section\n" + lines.joinToString("\n") + "\n",
                java.nio.charset.StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND,
            )
        }
    }

    private companion object {
        /** 每次 JVM 内只初始化一次证据文件，避免多次运行时表被反复追加 */
        val FILE_INITIALIZED = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    @Suppress("unused")
    private fun rowsForBudget(height: Int): Int = ceil(height.toDouble() / ROW_HEIGHT_PX).toInt()
}
