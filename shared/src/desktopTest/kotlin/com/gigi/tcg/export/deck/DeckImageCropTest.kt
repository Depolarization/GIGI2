// S4：导出卡组图贴图等比化的单测。
//
// 两部分：
//  1. centerCropSrcRect 纯函数：超宽 / 超高 / 同比例 / 1080 档真实槽位，断言裁出矩形宽高比与槽位一致（误差 ≤1%）；
//  2. 1080 档渲染级：喂合成 Skia 图，确认贴图真的画进槽位（不回退占位块），整图不硬拉。
//
// 文件名与既有 DeckImageTest.kt 区分，不与 data/update/*Test.kt 撞名。
package com.gigi.tcg.export.deck

import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.ui.export.DECK_DESKTOP_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.DeckExportTexts
import com.gigi.tcg.ui.export.ImageCropRect
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.centerCropSrcRect
import com.gigi.tcg.ui.export.computeDeckImageLayout
import kotlin.math.abs
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeckImageCropTest {

    private fun cropRatio(rect: ImageCropRect): Float =
        (rect.srcRight - rect.srcLeft).toFloat() / (rect.srcBottom - rect.srcTop)

    /** 截出矩形宽高比与槽位比例偏差 ≤1% */
    private fun assertMatchesSlot(rect: ImageCropRect, dstW: Int, dstH: Int) {
        val dstRatio = dstW.toFloat() / dstH
        val dev = abs(cropRatio(rect) / dstRatio - 1f)
        assertTrue(dev <= 0.01f, "槽 ${dstW}x$dstH：裁切比例 ${cropRatio(rect)} vs $dstRatio，偏差 $dev")
    }

    @Test
    fun `1600x2000 进 320x550 槽 center-crop`() {
        val r = centerCropSrcRect(1600, 2000, 320, 550)
        assertMatchesSlot(r, 320, 550)
        // 源更宽（0.8 > 0.582）⇒ 裁左右，高度全留
        assertEquals(0, r.srcTop)
        assertEquals(2000, r.srcBottom)
        assertTrue(r.srcRight - r.srcLeft < 1600)
    }

    @Test
    fun `同比例源图零裁切`() {
        val r = centerCropSrcRect(320, 550, 320, 550)
        assertEquals(0, r.srcLeft)
        assertEquals(0, r.srcTop)
        assertEquals(320, r.srcRight)
        assertEquals(550, r.srcBottom)
    }

    @Test
    fun `超宽源图裁左右`() {
        val r = centerCropSrcRect(2000, 1000, 320, 550)
        assertMatchesSlot(r, 320, 550)
        assertEquals(0, r.srcTop)
        assertEquals(1000, r.srcBottom)
        assertTrue(r.srcRight - r.srcLeft < 2000)
    }

    @Test
    fun `超高源图裁上下`() {
        val r = centerCropSrcRect(1000, 2000, 320, 550)
        assertMatchesSlot(r, 320, 550)
        assertEquals(0, r.srcLeft)
        assertEquals(1000, r.srcRight)
        assertTrue(r.srcBottom - r.srcTop < 2000)
    }

    @Test
    fun `1080 档真实槽位贴图比例偏差不超 1%`() {
        // 1080 档（scale=1.44 取整）：角色槽 173×288、行动槽 138×230；源图按接口 160×275
        listOf(173 to 288, 138 to 230).forEach { (dw, dh) ->
            val r = centerCropSrcRect(160, 275, dw, dh)
            assertMatchesSlot(r, dw, dh)
        }
    }

    /** 合成一张纯色 Skia 图（任意像素尺寸），供渲染级断言使用 */
    private fun solidImage(width: Int, height: Int): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.clear(0xFF2B2B2B.toInt())
        return surface.makeImageSnapshot()
    }

    @Test
    fun `1080 卡组图合成贴图全部入槽不回退占位`() {
        val deck = GcgDeck(
            id = 1,
            name = "甘雨迪奥娜凯亚",
            isValid = true,
            avatarCards = listOf("北风骑士·法尔伽", "纳西妲", "芙宁娜").mapIndexed { i, n ->
                GcgDeckCard(id = 1407 + i, name = n, image = "https://cdn/role$i.png", num = 1)
            },
            actionCards = List(6) { i ->
                GcgDeckCard(id = 214071 + i, name = "行动牌$i", image = "https://cdn/action$i.png", num = 1)
            },
        )
        val s = buildDeckImageSpec(
            deck = deck,
            deckTitle = "甘雨迪奥娜凯亚",
            nickname = "Oscuro",
            uid = "261958214",
            dateText = "2026-12-12",
            texts = DeckExportTexts.Chinese,
        )
        val layout = computeDeckImageLayout(s, SkiaTextMeasurer(bold = true), DECK_DESKTOP_CANVAS_WIDTH_PX)
        val roleImages = List(layout.roleSlots.size) { solidImage(160, 275) }
        val actionImages = List(layout.actionSlots.size) { solidImage(160, 275) }
        val (_, report) = renderDeckImage(s, layout, DeckRenderAssets.load(), roleImages, actionImages)

        assertEquals(layout.roleSlots.size + layout.actionSlots.size, report.cardsDrawn)
        assertEquals(0, report.placeholders)
        assertEquals(1080, report.width)
    }
}
