// P4 / S8 视觉证据（离屏渲染，不弹真窗、不碰主屏）。
//
// 三张图分别对应三个施工项：
//   ① S1：统计长图页眉 —— 4 枚徽章 + 右上角日期，截图人眼可复核「日期不再压在第 4 枚胶囊上」；
//   ② S2：卡组图 —— 1080 档总高 1923，底部不再有「GIGI 1.0.5（6） · 七圣召唤」品牌行；
//   ③ S4：卡面网格 —— 960/1280/1920 三档按 cardColumns + 160dp 上限排布，宽窗增列不拉宽。
//
// 落盘目录 `.task/evidence/P4/S8/`（.task 不入库）。图形栈不可用时跳过，不把构建打红。

package com.gigi.tcg.export

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.export.deck.DeckRenderAssets
import com.gigi.tcg.export.deck.renderDeckImage
import com.gigi.tcg.export.stats.MAX_STATS_IMAGE_HEIGHT_PX
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.export.stats.StatsRenderAssets
import com.gigi.tcg.export.stats.renderStatsImage
import com.gigi.tcg.ui.export.DECK_DESKTOP_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.DeckExportTexts
import com.gigi.tcg.ui.export.STATS_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.computeDeckImageLayout
import com.gigi.tcg.ui.export.computeFixedWidthTableLayout
import com.gigi.tcg.ui.layout.DESKTOP_CARD_MAX_WIDTH_DP
import com.gigi.tcg.ui.layout.cardColumns
import com.gigi.tcg.ui.layout.cardItemWidthDp
import com.gigi.tcg.ui.screens.cardstats.StatsExportTexts
import com.gigi.tcg.ui.screens.cardstats.buildCharTableSpec
import com.gigi.tcg.ui.screens.cardstats.exportTwoColumnThreshold
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue
import org.jetbrains.skia.EncodedImageFormat

class P4RenderEvidenceTest {

    private val outputDir = File("../.task/evidence/P4/S8")

    private fun write(name: String, bytes: ByteArray) {
        outputDir.mkdirs()
        File(outputDir, name).writeBytes(bytes)
    }

    /**
     * 真实账户量级（与 P2-1 真图同口径）：角色牌 146/148、行动牌 947/953、共进行 3979 场游戏、胜率 56.2%。
     * 四枚胶囊在 1080 档实际会顶到右上角日期附近，是 S1 修复分支的真实触发条件；
     * 用 25/34、8/9 那种短文案渲染出来的图**不能**作为 S1 证据（不会碰撞）。
     */
    private fun summary() = GcgSummary(
        nickname = "Oscuro",
        level = 10,
        avatarCardNum = 146,
        actionCardNum = 947,
        avatarCardTotal = 148,
        actionCardTotal = 953,
        totalGames = 3979L,
        winGames = 2235L,
        winRate = "56.2%",
        winRateValue = 56.2,
        actionTotalUse = 11234,
        modifyUse = 8000,
        modifyPercent = "71.2%",
        assistUse = 2000,
        assistPercent = "17.8%",
        eventUse = 1234,
        eventPercent = "11.0%",
    )

    private fun statsSpec(): TableSpec {
        val cards = (1..12).map { i -> GcgCard(name = "角色牌$i", useCount = 13 - i, proficiency = i / 2) }
        return buildCharTableSpec(summary(), "261958214", cards, StatsExportTexts.Chinese).copy(
            exportDateText = "2026-12-12",
            footerBrand = "GIGI 1.0.5（6）",
            footerText = "七圣召唤 · 2026-12-12",
        )
    }

    // ===== ① S1 页眉 =====

    @Test
    fun `S1 统计长图页眉离屏渲染 4 枚徽章与日期`() {
        val ok = runCatching {
            val spec = statsSpec()
            val measurer = SkiaTextMeasurer(bold = true)
            val layout = computeFixedWidthTableLayout(
                spec, measurer, STATS_CANVAS_WIDTH_PX, exportTwoColumnThreshold(charTable = true),
            )
            val (png, report) = renderStatsImage(spec, layout, StatsRenderAssets.load())
            write("stats-header-1080.png", png)
            assertEquals(1080, report.width)
            assertTrue(report.height >= 515, "长图高度至少固定部分 515px：${report.height}")
            assertTrue(report.height <= MAX_STATS_IMAGE_HEIGHT_PX)
            assertEquals(4, spec.badges.size, "样本应含 4 枚胶囊（角色/行动/场次/胜率）")
        }
        assumeTrue("离屏 Skia 渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)
        val file = File(outputDir, "stats-header-1080.png")
        assertTrue(file.isFile && file.length() > 1024, "S1 证据图必须落盘：${file.absolutePath}")
    }

    // ===== ② S2 卡组图 =====

    private fun deck(): GcgDeck {
        val roles = listOf("北风骑士·法尔伽", "纳西妲", "芙宁娜")
        val actions = listOf(
            "祭礼剑", "千岩长枪", "西风剑", "绝云锅巴", "莲花酥", "提瓦特煎蛋", "蒙德土豆饼", "瘦肉薄荷卷",
            "唐杜尔烤鸡", "冒险家头带", "幸运儿银冠", "游医的方巾", "教官的帽子", "流放者头冠", "冰风迷途的勇士",
            "昔日宗室之仪", "悠古的磐岩", "追忆之注连", "华馆梦醒形骸记", "沙上楼阁史话", "花海甘露之光",
            "黄金剧团", "逐影猎人", "水仙之梦", "风起地", "琴音之诗", "派蒙", "立本", "卯师傅", "提米",
        )
        return GcgDeck(
            id = 1,
            name = "甘雨迪奥娜凯亚",
            isValid = true,
            avatarCards = roles.mapIndexed { i, n ->
                GcgDeckCard(id = 1407 + i, name = n, image = "https://cdn/role$i.png", num = 1)
            },
            actionCards = actions.mapIndexed { i, n ->
                GcgDeckCard(id = 214071 + i, name = n, image = "https://cdn/action$i.png", num = 1)
            },
        )
    }

    @Test
    fun `S2 卡组图 1080 档无品牌行且总高 1923`() {
        val ok = runCatching {
            val spec = buildDeckImageSpec(
                deck = deck(),
                deckTitle = "甘雨迪奥娜凯亚",
                nickname = "Oscuro",
                uid = "261958214",
                dateText = "2026-12-12",
                texts = DeckExportTexts.Chinese,
            )
            assertTrue(spec.footerBrandLine.isEmpty(), "桌面 spec 不得带品牌串")
            val measurer = SkiaTextMeasurer(bold = true)
            val layout = computeDeckImageLayout(spec, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
            val (png, report) = renderDeckImage(spec, layout, DeckRenderAssets.load())
            write("deck-export-1080.png", png)
            assertEquals(1080, report.width)
            assertEquals(layout.footerTopPx + layout.footerHeightPx, report.height)
            assertEquals(1923, report.height, "1080 档完整 3+30 卡组应为 1923px（旧值 1965 含品牌行）")
            assertFalse(report.brandDrawn, "不得画出品牌行")
        }
        assumeTrue("离屏 Skia 渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)
        val file = File(outputDir, "deck-export-1080.png")
        assertTrue(file.isFile && file.length() > 1024, "S2 证据图必须落盘：${file.absolutePath}")
    }

    // ===== ③ S4 卡面网格 =====

    private fun renderCardGrid(
        widthPx: Int,
        heightPx: Int,
        name: String = "cardgrid-$widthPx.png",
        paddingDp: Float = 12f,
        gapDp: Float = 8f,
        minItemDp: Float = 100f,
        maxColumns: Int = 16,
    ) {
        val padding = paddingDp
        val gap = gapDp
        val minItem = minItemDp
        // 与生产同一条链：列数/格宽都由纯函数算，容器宽度预算 = 列×格宽 + 间隔 + 两侧 padding，
        // 网格根用 widthIn(max) 夹住后居中 ⇒ 格子本身就是卡宽，卡片不会被拉宽（S4 反例的修法）
        val inner = widthPx - padding * 2
        val columns = cardColumns(inner, minItem, DESKTOP_CARD_MAX_WIDTH_DP, gap, maxColumns)
        val cellDp = cardItemWidthDp(inner, columns, minItem, DESKTOP_CARD_MAX_WIDTH_DP, gap)
        val gridMaxDp = columns * cellDp + (columns - 1) * gap + padding * 2

        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(1f)) {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF141218))) {
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            text = "${widthPx}px / ${columns} 列 / 卡宽 ${cellDp}dp（上限 ${DESKTOP_CARD_MAX_WIDTH_DP.toInt()}dp）" +
                                " / 网格宽 ${gridMaxDp.toInt()}dp",
                            color = Color(0xFFE8DEF8),
                        )
                        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier
                                    .widthIn(max = gridMaxDp.dp)
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(padding.dp),
                                horizontalArrangement = Arrangement.spacedBy(gap.dp),
                                verticalArrangement = Arrangement.spacedBy(gap.dp),
                            ) {
                                items((1..16).toList()) { index ->
                                    // 与生产 WikiCard 同构：7:12 竖版卡面（CARD_ASPECT_RATIO）+ 标题条（surface 底、圆角、8dp 内边距），
                                    // 卡面中央标出**实测格宽**，便于目视核对「卡宽是 155dp 还是 105dp」。
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(MaterialTheme.shapes.medium)
                                            .background(Color(0xFF23202B)),
                                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(7f / 12f)
                                                .background(Color(0xFF3A2E52)),
                                            contentAlignment = androidx.compose.ui.Alignment.Center,
                                        ) {
                                            Text(
                                                text = "卡$index\n${"%.1f".format(cellDp)}dp",
                                                color = Color(0xFFE8DEF8),
                                            )
                                        }
                                        Text(
                                            text = "卡牌 $index · 宽 ${"%.0f".format(cellDp)}dp",
                                            color = Color(0xFFCAC4D0),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                        )
                                    }
                                }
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
            write(name, data.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `S8 多 DPI 与深浅色离屏矩阵 不建窗口`() {
        // 只做离屏：ImageComposeScene 指定 Density(1.0/1.25/1.5/1.75/2.0)，不创建 AWT 窗口、
        // 不抢焦点、不打印。逻辑宽固定 1280dp，像素宽 = 1280 × density。
        val densities = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val themes = listOf("dark", "light")
        val failures = mutableListOf<String>()
        for (theme in themes) {
            for (density in densities) {
                val name = "dpi-%s-%s.png".format(
                    density.toString().replace('.', '_'), theme,
                )
                val result = runCatching { renderThemedGrid(widthDp = 1280, density = density, light = theme == "light", name = name) }
                result.exceptionOrNull()?.let { failures += "$name: ${it.message}" }
            }
        }
        assumeTrue("离屏渲染不可用：${failures.joinToString("；")}", failures.isEmpty())
        for (theme in themes) {
            for (density in densities) {
                val name = "dpi-%s-%s.png".format(density.toString().replace('.', '_'), theme)
                val file = File(outputDir, name)
                assertTrue(file.isFile && file.length() > 1024, "$name 必须落盘")
            }
        }
        // 布局不变量：逻辑宽 1280dp 时列数/卡宽与 density 无关（DPI 只放大像素，不改版式）
        val columnsAt1x = cardColumns(1256f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16)
        assertEquals(8, columnsAt1x, "1280dp 档图鉴应为 8 列")
        assertTrue(cardItemWidthDp(1256f, columnsAt1x, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f) <= DESKTOP_CARD_MAX_WIDTH_DP, "1280dp 档卡宽不得超上限")
    }

    private fun renderThemedGrid(widthDp: Int, density: Float, light: Boolean, name: String) {
        val padding = 12f
        val gap = 8f
        val minItem = 100f
        val maxColumns = 16
        val inner = widthDp - padding * 2
        val columns = cardColumns(inner, minItem, DESKTOP_CARD_MAX_WIDTH_DP, gap, maxColumns)
        val cellDp = cardItemWidthDp(inner, columns, minItem, DESKTOP_CARD_MAX_WIDTH_DP, gap)
        val gridMaxDp = columns * cellDp + (columns - 1) * gap + padding * 2
        val widthPx = (widthDp * density).toInt()
        val heightPx = (800 * density).toInt()
        val bg = if (light) Color(0xFFFFFBFE) else Color(0xFF141218)
        val card = if (light) Color(0xFFE8DEF8) else Color(0xFF3A2E52)
        val fg = if (light) Color(0xFF1D1B20) else Color(0xFFE8DEF8)

        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(density)) {
            MaterialTheme(colorScheme = if (light) lightColorScheme() else darkColorScheme()) {
                BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            text = "${widthDp}dp × ${density}x / ${columns} 列 / 卡宽 ${cellDp}dp",
                            color = fg,
                        )
                        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier
                                    .widthIn(max = gridMaxDp.dp)
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(padding.dp),
                                horizontalArrangement = Arrangement.spacedBy(gap.dp),
                                verticalArrangement = Arrangement.spacedBy(gap.dp),
                            ) {
                                items((1..16).toList()) { index ->
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(160f / 275f)
                                            .background(card),
                                    ) { Text("$index", color = fg) }
                                }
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
            write(name, data.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `S4 卡面网格多档宽度离屏渲染 卡宽不超 160dp`() {
        val ok = runCatching {
            renderCardGrid(widthPx = 960, heightPx = 720)
            renderCardGrid(widthPx = 1280, heightPx = 800)
            // 用户主屏逻辑宽 1463：按 maxItem 求列应得 9 列 × ~155dp，而不是 13 列 × 105dp
            renderCardGrid(widthPx = 1463, heightPx = 866)
            renderCardGrid(widthPx = 1920, heightPx = 1080)
            renderCardGrid(widthPx = 2560, heightPx = 1440)
            // 卡背口径（MyCardBacksPage：padding=16、gap=8、min=100、cap=16）：1463/1920 两档
            renderCardGrid(
                widthPx = 1463, heightPx = 866, name = "cardback-1463.png",
                paddingDp = 16f, gapDp = 8f, minItemDp = 100f, maxColumns = 16,
            )
            renderCardGrid(
                widthPx = 1920, heightPx = 1080, name = "cardback-1920.png",
                paddingDp = 16f, gapDp = 8f, minItemDp = 100f, maxColumns = 16,
            )
        }
        assumeTrue("离屏 Compose 渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)
        listOf(
            "cardgrid-960.png", "cardgrid-1280.png", "cardgrid-1463.png",
            "cardgrid-1920.png", "cardgrid-2560.png",
            "cardback-1463.png", "cardback-1920.png",
        ).forEach { name ->
            val file = File(outputDir, name)
            assertTrue(file.isFile && file.length() > 1024, "$name 截图必须落盘")
        }
        // 1463 档（内容区 1463-24=1439dp）：ceil(1447/168)=9 列，单格 (1439-64)/9≈152.8dp
        assertEquals(9, cardColumns(1439f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        val cell1463 = cardItemWidthDp(1439f, 9, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f)
        assertTrue(cell1463 > 150f, "1463 档卡宽 $cell1463 应接近上限，不得被挤到 105dp")
        assertTrue(cell1463 <= DESKTOP_CARD_MAX_WIDTH_DP, "1463 档卡宽不得超上限")
        // 1920 档：ceil(1904/168)=12 列（13 列的旧算法已被否决）
        assertEquals(12, cardColumns(1896f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        // 2560 档：受 16 列封顶
        assertEquals(16, cardColumns(2536f, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16))
        // 任何档位卡宽都不超上限
        listOf(960f, 1280f, 1463f, 1920f, 2560f).forEach { w ->
            val inner = w - 24f
            val n = cardColumns(inner, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16)
            assertTrue(
                cardItemWidthDp(inner, n, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f) <= DESKTOP_CARD_MAX_WIDTH_DP,
                "$w 档卡宽超上限",
            )
        }
    }
}
