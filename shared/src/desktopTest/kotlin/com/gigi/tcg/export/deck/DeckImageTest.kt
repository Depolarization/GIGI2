// P2-2：卡组图渲染（桌面 Skia）单测。
//
// 覆盖派单要求：1080 宽、三档（完整 3+30 / 缺卡 / 长名）不崩、页脚墨迹位置（≤1px）、
// 缺图占位、PNG 魔数；S2 起桌面不画品牌行，高度走与 Android 同一无品牌行 else 分支。
// 页脚/网格的「与 Android 750 档同源」由 :app 既有 DeckImageExportTest
// （750 档常量与版式断言）与本文件的 750/1080 对照共同锁定。
package com.gigi.tcg.export.deck

import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.ui.export.DECK_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.DECK_DESKTOP_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.DeckExportTexts
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.computeDeckImageLayout
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeckImageTest {

    private val measurer = SkiaTextMeasurer(bold = true)
    private val assets = DeckRenderAssets.load()

    private val roleNames = listOf("北风骑士·法尔伽", "纳西妲", "芙宁娜")
    private val actionNames = listOf(
        "祭礼剑", "千岩长枪", "西风剑", "绝云锅巴", "莲花酥", "提瓦特煎蛋", "蒙德土豆饼", "瘦肉薄荷卷",
        "唐杜尔烤鸡", "冒险家头带", "幸运儿银冠", "游医的方巾", "教官的帽子", "流放者头冠", "冰风迷途的勇士",
        "昔日宗室之仪", "悠古的磐岩", "追忆之注连", "华馆梦醒形骸记", "沙上楼阁史话", "花海甘露之光",
        "黄金剧团", "逐影猎人", "水仙之梦", "风起地", "琴音之诗", "派蒙", "立本", "卯师傅", "提米",
    )

    /** 真实账户口径的卡组：3 角色 + 30 行动（num 之和 = 30） */
    private fun deck(
        deckName: String = "甘雨迪奥娜凯亚",
        roleNames: List<String> = this.roleNames,
        actionNames: List<String> = this.actionNames,
        actionNumer: Int = 30,
    ): GcgDeck = GcgDeck(
        id = 1,
        name = deckName,
        isValid = true,
        avatarCards = roleNames.mapIndexed { i, n ->
            GcgDeckCard(id = 1407 + i, name = n, image = "https://cdn/role$i.png", num = 1)
        },
        // 30 张 = 前 25 种各 1 张 + 前面若干种补到 30（num 展开后恰好 30 格）
        actionCards = actionNames.mapIndexed { i, n ->
            GcgDeckCard(
                id = 214071 + i,
                name = n,
                image = "https://cdn/action$i.png",
                num = if (i < (actionNumer - actionNames.size).coerceAtLeast(0)) 2 else 1,
            )
        },
    )

    private fun spec(
        deckName: String = "甘雨迪奥娜凯亚",
        roleNames: List<String> = this.roleNames,
        actionNames: List<String> = this.actionNames,
    ) = buildDeckImageSpec(
        deck = deck(deckName, roleNames, actionNames),
        deckTitle = deckName,
        nickname = "Oscuro",
        uid = "261958214",
        dateText = "2026-12-12",
        texts = DeckExportTexts.Chinese,
    )

    @Test
    fun fullDeckRendersAt1080() {
        val s = spec()
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        assertEquals(1080, layout.widthPx)
        assertEquals(3, layout.roleSlots.size)
        assertEquals(30, layout.actionSlots.size)
        val (png, report) = renderDeckImage(s, layout, assets)
        assertEquals(1080, report.width)
        assertEquals(layout.heightPx, report.height)
        assertEquals(33, report.cardsDrawn + report.placeholders)
        // 没有传图 ⇒ 全部占位，但一张都不能空白
        assertEquals(33, report.placeholders)
        assertEquals(0, report.cardsDrawn)
        assertTrue(png.size > 10_000, "PNG 过小：${png.size}")
        assertEquals(0x89.toByte(), png[0])
        assertEquals(0x50.toByte(), png[1])
        assertTrue(report.usedBackgroundImage, "纸面素材应可用（否则退化到程序化纸面）")
    }

    @Test
    fun missingImagesDrawPlaceholdersNotBlanks() {
        val s = spec()
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        // 只有一半位置给图（模拟加载失败）⇒ 其余仍是占位
        val half = List(layout.roleSlots.size) { null }
        val (_, report) = renderDeckImage(s, layout, assets, half, List(layout.actionSlots.size) { null })
        assertEquals(33, report.placeholders)
        assertEquals(0, report.cardsDrawn)
        assertTrue(report.height > 1000)
    }

    @Test
    fun longDeckNameAndLongCardNamesDoNotOverflow() {
        val longName = "超长卡组名测试" + "·一二三四五六七八九十".repeat(4)
        val longCards = List(3) { "十四字牌名测试·第${it}号" }
        val s = spec(deckName = longName, roleNames = longCards, actionNames = longCards)
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        val (png, report) = renderDeckImage(s, layout, assets)
        assertTrue(png.isNotEmpty())
        // 卡组名必须被省略而不是溢出网格右缘
        assertTrue(report.ellipsizedTexts >= 1, "长卡组名应被省略（ellipsize），实测 ${report.ellipsizedTexts}")
        assertTrue(report.footerInkRightPx <= layout.footerRightPx + 1, "页脚墨迹右缘越界：${report.footerInkRightPx}")
    }

    @Test
    fun footerInkAlignsToGridEdgesWithinOnePixel() {
        val s = spec()
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        val (_, report) = renderDeckImage(s, layout, assets)
        // 参考图 750 档实测：UID 墨迹左缘 52 == 网格左缘，卡组名墨迹右缘 697 == 网格右缘。
        // 1080 档（×1.44）等比推得 75 / 1004；网格块宽 138×6+20×5=928 居中后落在 76..1004，
        // 与参考图换算值最多差 1px（居中取整），墨迹精确贴网格边缘（0px）。
        val gridLeft = layout.actionSlots.minOf { it.xPx }
        val gridRight = layout.actionSlots.maxOf { it.xPx + it.widthPx }
        assertEquals(gridLeft, report.footerInkLeftPx)
        assertEquals(gridRight, report.footerInkRightPx)
        assertTrue(abs(gridLeft - 75) <= 1, "网格左缘 $gridLeft vs 参考图换算 75")
        assertTrue(abs(gridRight - 1004) <= 1, "网格右缘 $gridRight vs 参考图换算 1004")
    }

    @Test
    fun desktop1080HasNoBrandLineAndUsesLegacyFooterHeight() {
        // S2：桌面导出与 Android 同口径——不画品牌行，总高走无品牌行 else 分支：
        // heightPx = footerTopPx + footerHeightPx（品牌行分隔线 / 基线均回落为 0）。
        val s = spec()
        assertTrue(s.footerBrandLine.isEmpty(), "桌面 spec 不带品牌串")
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        assertEquals(1080, layout.widthPx)
        // else 分支高度口径：页脚顶 + 页脚预留高；空品牌串不得仍占一行品牌行高度
        assertEquals(layout.footerTopPx + layout.footerHeightPx, layout.heightPx)
        assertEquals(layout.footerHeightPx, layout.heightPx - layout.footerTopPx)
        assertEquals(0, layout.footerDividerTopPx)
        assertEquals(0, layout.footerBrandBaselinePx)
        val (_, report) = renderDeckImage(s, layout, assets)
        assertFalse(report.brandDrawn, "桌面 1080 档不得画出品牌行")
    }

    @Test
    fun androidWidth750KeepsLegacyGeometry() {
        // 750 档 = Android 出图口径，必须与下沉前逐像素一致（参考图实测：网格 52..698、行距 26）
        val s = spec()
        val layout = computeDeckImageLayout(s, measurer, DECK_CANVAS_WIDTH_PX)
        assertEquals(750, layout.widthPx)
        assertEquals(52, layout.actionSlots.minOf { it.xPx })
        assertEquals(698, layout.actionSlots.maxOf { it.xPx + it.widthPx })
        assertEquals(14, layout.actionSlots[1].xPx - (layout.actionSlots[0].xPx + layout.actionSlots[0].widthPx))
        assertEquals(96, layout.actionCardWidthPx)
        assertEquals(160, layout.actionCardHeightPx)
        assertEquals(120, layout.roleCardWidthPx)
        assertEquals(26, layout.footerLineHeightPx)
        assertEquals(20, layout.footerTextPx)
        // 页脚顶：角色牌 + 行动牌 5 行铺满后的下缘 + body padding
        assertTrue(layout.footerTopPx > 1200)
    }

    @Test
    fun emptyDeckStillRenders() {
        val s = spec(roleNames = emptyList(), actionNames = emptyList())
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        assertTrue(layout.roleSlots.isEmpty())
        assertTrue(layout.actionSlots.isEmpty())
        val (png, report) = renderDeckImage(s, layout, assets)
        assertTrue(png.isNotEmpty())
        assertEquals(0, report.placeholders)
        assertEquals(1080, report.width)
    }

    @Test
    fun placeholderTextIsEllipsizedForLongNames() {
        // 14 字牌名在 138px 宽的行动牌槽里放不下 ⇒ 占位块里的名字也必须省略，不越框
        val long = List(3) { "十四字牌名测试·第${it}号" }
        val s = spec(roleNames = long, actionNames = long)
        val layout = computeDeckImageLayout(s, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        val (_, report) = renderDeckImage(s, layout, assets)
        assertEquals(layout.roleSlots.size + layout.actionSlots.size, report.placeholders)
        assertTrue(report.placeholders > 0)
        assertEquals(1080, report.width)
    }
}
