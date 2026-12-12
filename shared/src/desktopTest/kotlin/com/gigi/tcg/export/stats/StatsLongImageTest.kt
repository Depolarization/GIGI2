// P2-1：桌面统计长图渲染的验收单测（真 Skia 渲染，不用 mock）。
//
// 守四件事（用户点名）：
//   ① 渲染尺寸宽恒 1080；② 空态不崩；③ 超长列表撞高度上限时给可读异常；④ 页脚含版本串。

package com.gigi.tcg.export.stats

import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.ui.export.STATS_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.computeFixedWidthTableLayout
import com.gigi.tcg.ui.export.computeTableLayout
import com.gigi.tcg.ui.screens.cardstats.StatsExportTexts
import com.gigi.tcg.ui.screens.cardstats.buildActionTableSpec
import com.gigi.tcg.ui.screens.cardstats.buildCharTableSpec
import com.gigi.tcg.ui.screens.cardstats.exportTwoColumnThreshold
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertTrue

class StatsLongImageTest {

    private val texts = StatsExportTexts.Chinese

    /** 真实账户量级（Oscuro / 3979 场 / 56.2%），字段口径照 GcgSummary 定义 */
    private fun summary(games: Long = 3979L, winRate: String = "56.2%") = GcgSummary(
        nickname = "Oscuro",
        level = 10,
        avatarCardNum = 25,
        actionCardNum = 8,
        avatarCardTotal = 34,
        actionCardTotal = 9,
        totalGames = games,
        winGames = 2235L,
        winRate = winRate,
        winRateValue = 56.2,
        actionTotalUse = 11234,
        modifyUse = 8000,
        modifyPercent = "71.2%",
        assistUse = 2000,
        assistPercent = "17.8%",
        eventUse = 1234,
        eventPercent = "11.0%",
    )

    private fun charCards(n: Int) = (1..n).map { i ->
        GcgCard(name = "角色牌$i", useCount = n - i + 1, proficiency = (n - i) / 2)
    }

    private fun actionCards(n: Int) = (1..n).map { i ->
        GcgCard(name = "行动牌$i", cardType = "CardTypeModify", useCount = n - i + 1)
    }

    private fun spec(
        charTable: Boolean = true,
        charCount: Int = 12,
        actionCount: Int = 12,
    ): TableSpec {
        val s = summary()
        val base = if (charTable) {
            buildCharTableSpec(s, "261958214", charCards(charCount), texts)
        } else {
            buildActionTableSpec(s, "261958214", actionCards(actionCount), texts)
        }
        return base.copy(
            exportDateText = "2026-12-12",
            footerBrand = "GIGI 1.0.5（6）",
            footerText = "七圣召唤 · 2026-12-12",
            avatarUrl = "https://example.invalid/avatar.png",
        )
    }

    private fun render(spec: TableSpec): StatsRenderReport {
        val measurer = SkiaTextMeasurer(bold = true)
        val layout = computeFixedWidthTableLayout(
            spec, measurer, STATS_CANVAS_WIDTH_PX, exportTwoColumnThreshold(charTable = true),
        )
        val (png, report) = renderStatsImage(spec, layout, StatsRenderAssets.load())
        assertTrue(png.size > 1000, "PNG 字节数过小：${png.size}")
        return report
    }

    @Test
    fun widthIsAlways1080() {
        assertEquals(1080, STATS_CANVAS_WIDTH_PX)
        assertEquals(1080, render(spec(charTable = true)).width)
        assertEquals(1080, render(spec(charTable = false)).width)
        // 双栏形态（行动牌 > 60 行）同样是 1080
        assertEquals(1080, render(spec(charTable = false, actionCount = 120)).width)
    }

    @Test
    fun pngBytesStartWithPngMagic() {
        val measurer = SkiaTextMeasurer(bold = true)
        val s = spec()
        val layout = computeFixedWidthTableLayout(s, measurer, STATS_CANVAS_WIDTH_PX, Int.MAX_VALUE)
        val (png, _) = renderStatsImage(s, layout, StatsRenderAssets.load())
        assertEquals(0x89.toByte(), png[0])
        assertEquals('P'.code.toByte(), png[1])
        assertEquals('N'.code.toByte(), png[2])
        assertEquals('G'.code.toByte(), png[3])
    }

    @Test
    fun emptyDataRendersWithoutCrash() {
        // 真实空态：服务端返回的卡牌列表为空（新号 / 未打过牌），只剩页眉 + 空表头 + 页脚
        val s = summary(games = 0, winRate = "0%")
        val empty = buildCharTableSpec(s, "261958214", emptyList(), texts).copy(
            exportDateText = "2026-12-12",
            footerBrand = "GIGI 1.0.5（6）",
            footerText = "七圣召唤 · 2026-12-12",
        )
        assertEquals(0, empty.rows.size)
        val report = render(empty)
        assertEquals(1080, report.width)
        // 高度 = 页眉 + 标题带 + 表头 + 页脚（没有数据行）
        assertTrue(report.height in 300..900, "空态高度异常：${report.height}")
        // 无头像 URL ⇒ 不画头像占位（也不留空白，页眉文字照常从左边距起排）
        assertTrue(!report.avatarDrawn)
    }

    @Test
    fun avatarFallbackWhenImageMissingStillRenders() {
        // 头像 URL 有值但取图失败（渲染层拿到 null）⇒ 画昵称首字占位，不得空白/崩溃
        val s = spec()
        val measurer = SkiaTextMeasurer(bold = true)
        val layout = computeFixedWidthTableLayout(s, measurer, STATS_CANVAS_WIDTH_PX, Int.MAX_VALUE)
        val (png, report) = renderStatsImage(s, layout, StatsRenderAssets.load(), avatar = null)
        assertTrue(png.isNotEmpty())
        assertEquals(false, report.avatarDrawn)
    }

    @Test
    fun overLongTableHitsHeightCapWithReadableError() {
        // 2000 行 × 50px ≈ 10 万 px，远超 32760 上限 ⇒ 必须在分配 Surface 之前拒绝
        val measurer = SkiaTextMeasurer(bold = true)
        val longSpec = spec(charTable = true, charCount = 2000)
        val layout = computeTableLayout(longSpec, measurer, Int.MAX_VALUE)
        assertTrue(layout.heightPx > MAX_STATS_IMAGE_HEIGHT_PX)
        val failure = assertFailsWith<IOException> {
            renderStatsImage(longSpec, layout, StatsRenderAssets.load())
        }
        assertContains(failure.message.orEmpty(), "超过桌面单图上限")
    }

    @Test
    fun thirtyRowTableStaysWithinCap() {
        // 「超长」基准档（角色 + 行动各 30+ 行）必须能正常出图
        val charReport = render(spec(charTable = true, charCount = 34))
        val actionReport = render(spec(charTable = false, actionCount = 34))
        assertEquals(1080, charReport.width)
        assertEquals(1080, actionReport.width)
        assertTrue(charReport.height < MAX_STATS_IMAGE_HEIGHT_PX)
        assertTrue(actionReport.height < MAX_STATS_IMAGE_HEIGHT_PX)
    }

    @Test
    fun footerCarriesGigiVersionAndDate() {
        val footer = statsFooterLine(spec())
        assertContains(footer, "GIGI 1.0.5（6）")
        assertContains(footer, "七圣召唤")
        assertContains(footer, "2026-12-12")
    }

    @Test
    fun twoColumnThresholdMatchesAndroidRule() {
        // 角色牌恒单栏；行动牌 > 60 行双栏（与 :app 同一常量，P2-1 只搬不改）
        assertEquals(Int.MAX_VALUE, exportTwoColumnThreshold(charTable = true))
        assertEquals(60, exportTwoColumnThreshold(charTable = false))
    }

    @Test
    fun fixedWidthLayoutFillsContentAreaExactly() {
        val measurer = SkiaTextMeasurer(bold = true)
        for (s in listOf(spec(charTable = true), spec(charTable = false, actionCount = 120))) {
            val layout = computeFixedWidthTableLayout(s, measurer, STATS_CANVAS_WIDTH_PX, exportTwoColumnThreshold(s.title == texts.actionTitle))
            assertEquals(1080, layout.widthPx)
            // 列宽之和必须精确等于单栏带宽（否则表盒右缘会差 1~2px）
            assertEquals(layout.bandWidthPx, layout.columnWidth.sum())
            val used = layout.bandWidthPx * layout.columnsPerBand + (if (layout.columnsPerBand == 2) 15 else 0)
            // 双栏时 (内容宽 − 15) 为奇数会留 1px 余量，允许 ≤2px 差
            assertTrue(used <= com.gigi.tcg.ui.export.statsContentWidthPx(1080))
            assertTrue(used >= com.gigi.tcg.ui.export.statsContentWidthPx(1080) - 2)
        }
    }

    @Test
    fun longActionTableStaysTwoColumnAtFixedWidth() {        // Android 判据是「行数 > 60 即双栏」；定宽 1080 不能因此退单栏而把页高翻倍
        val measurer = SkiaTextMeasurer(bold = true)
        val wide = spec(charTable = false, actionCount = 96)
        val layout = computeFixedWidthTableLayout(
            wide, measurer, STATS_CANVAS_WIDTH_PX, exportTwoColumnThreshold(charTable = false),
        )
        assertEquals(2, layout.columnsPerBand)
        assertEquals(48, layout.rowsPerBand)
        assertEquals(1080, layout.widthPx)
        // 半宽 = (1080−56−15)/2 = 504~505，两栏合计不超内容宽
        assertTrue(layout.bandWidthPx * 2 + 15 <= com.gigi.tcg.ui.export.statsContentWidthPx(1080))
    }

    @Test
    fun longBadgeRowPushesDateBelowBadges() {
        // 真实账户 4 个胶囊（146/148、947/953、3979 场、56.2%）会把日期压到胶囊内边距上 ⇒ 日期应下移到胶囊行下方
        val measurer = SkiaTextMeasurer(bold = true)
        val wideBadges = listOf("角色牌 146/148", "行动牌 947/953", "共进行 3979 场游戏", "胜率 56.2%")

        fun dateTopFor(spec: TableSpec): Int {
            val layout = computeFixedWidthTableLayout(spec, measurer, STATS_CANVAS_WIDTH_PX, Int.MAX_VALUE)
            val (png, _) = renderStatsImage(spec, layout, StatsRenderAssets.load())
            val img = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(png))
            // 右上角区域（排除 logo 的蓝色块）找最上面的「弱化文字色」行
            for (y in 60 until 240) {
                for (x in (1080 - 200) until (1080 - 24)) {
                    val rgb = img.getRGB(x, y) and 0xFFFFFF
                    if (nearMuted(rgb)) return y
                }
            }
            return -1
        }

        val base = spec(charTable = true)
        val shortDateTop = dateTopFor(base.copy(badges = base.badges.take(3)))
        val longDateTop = dateTopFor(base.copy(badges = wideBadges))
        assertTrue(shortDateTop in 150..185, "短胶囊时日期应在 logo 下方 y≈155，实测 $shortDateTop")
        assertTrue(longDateTop > shortDateTop + 8, "长胶囊时日期应下移，实测 $longDateTop vs $shortDateTop")
        assertTrue(longDateTop < 240, "下移后仍在页眉块内，实测 $longDateTop")
    }

    private fun nearMuted(rgb: Int): Boolean {
        val target = com.gigi.tcg.ui.export.COLOR_MUTED_TEXT and 0xFFFFFF
        val dr = kotlin.math.abs(((rgb shr 16) and 0xFF) - ((target shr 16) and 0xFF))
        val dg = kotlin.math.abs(((rgb shr 8) and 0xFF) - ((target shr 8) and 0xFF))
        val db = kotlin.math.abs((rgb and 0xFF) - (target and 0xFF))
        return dr < 46 && dg < 46 && db < 46
    }
}
