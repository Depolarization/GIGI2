// 卡组图贴图口径的单测（2026-12-15 起与 Android 严格对齐）。
//
// 历史：本文件原名「等比裁切」测试，锁的是 center-crop 贴图（`centerCropSrcRect`）。
// 用户 2026-12-15 要求「Windows 导出图严格对齐安卓版」后，桌面改成与 Android 同一条写法
// **整图铺满槽位**，裁切函数随之删除；本文件改为锁三件事：
//  1. 750 档（与 Android 同宽）渲染级：合成贴图全部入槽、不回落占位块；
//  2. 不满 3 角色 / 30 行动时，缺的格子进 `emptySlots`（画虚线），不能挤成占位块或错位居中；
//  3. 满编卡组（3+30）`emptySlots` 为空 —— 保证这次改造对既有出图零影响。
//
// 文件名保持 `DeckImageCropTest`（与既有 DeckImageTest.kt 区分、不与 data/update/*Test.kt 撞名）。
package com.gigi.tcg.export.deck

import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.ui.export.DECK_DESKTOP_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.DECK_ROLE_CARD_COUNT
import com.gigi.tcg.ui.export.DeckExportTexts
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.computeDeckImageLayout
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeckImageCropTest {

    private fun deck(roleCount: Int, actionCount: Int) = GcgDeck(
        id = 1,
        name = "测试卡组",
        isValid = true,
        avatarCards = List(roleCount) { i ->
            GcgDeckCard(id = 1407 + i, name = "角色$i", image = "https://cdn/role$i.png", num = 1)
        },
        actionCards = List(actionCount) { i ->
            GcgDeckCard(id = 214071 + i, name = "行动牌$i", image = "https://cdn/action$i.png", num = 1)
        },
    )

    private fun spec(roleCount: Int, actionCount: Int) = buildDeckImageSpec(
        deck = deck(roleCount, actionCount),
        deckTitle = "测试卡组",
        nickname = "Oscuro",
        uid = "261958214",
        dateText = "2026-12-15",
        texts = DeckExportTexts.Chinese,
    )

    /** 合成一张纯色 Skia 图（任意像素尺寸），供渲染级断言使用 */
    private fun solidImage(width: Int, height: Int): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.clear(0xFF2B2B2B.toInt())
        return surface.makeImageSnapshot()
    }

    @Test
    fun `1200 档满编卡组合成贴图全部入槽且不回退占位`() {
        val s = spec(roleCount = 3, actionCount = 6) // 6 个种类 × 1 张 = 6 格
        val layout = computeDeckImageLayout(s, SkiaTextMeasurer(bold = true), DECK_DESKTOP_CANVAS_WIDTH_PX)
        // 桌面画布宽必须与 Android 同档
        assertEquals(1200, layout.widthPx)
        assertEquals(1f, layout.scale)

        val roleImages = List(layout.roleSlots.size) { solidImage(160, 275) }
        val actionImages = List(layout.actionSlots.size) { solidImage(160, 275) }
        val (_, report) = renderDeckImage(s, layout, DeckRenderAssets.load(), roleImages, actionImages)

        assertEquals(layout.roleSlots.size + layout.actionSlots.size, report.cardsDrawn)
        assertEquals(0, report.placeholders)
        assertEquals(1200, report.width)
    }

    @Test
    fun `不满编时缺位进 emptySlots 且角色按 3 列模板排`() {
        val s = spec(roleCount = 2, actionCount = 4)
        val layout = computeDeckImageLayout(s, SkiaTextMeasurer(bold = true), DECK_DESKTOP_CANVAS_WIDTH_PX)

        assertEquals(2, layout.roleSlots.size, "只有 2 张角色，实牌槽位就该是 2 个")
        // 角色格固定 3 列模板：缺 1 列；行动格补到 30 个，缺 26 格
        assertEquals(DECK_ROLE_CARD_COUNT - 2 + (30 - 4), layout.emptySlots.size)

        val roleImages = List(layout.roleSlots.size) { solidImage(160, 275) }
        val actionImages = List(layout.actionSlots.size) { solidImage(160, 275) }
        val (_, report) = renderDeckImage(s, layout, DeckRenderAssets.load(), roleImages, actionImages)
        // 空位只是虚线框，不计入 cardsDrawn / placeholders
        assertEquals(2 + 4, report.cardsDrawn)
        assertEquals(0, report.placeholders)
    }

    @Test
    fun `满编 3 角色 30 行动没有任何空位`() {
        // 6 个种类各 5 张 = 30 张行动牌（canProduceDeck 同口径：每种上限 2 属于校验层，版式层不拦）
        val s = spec(roleCount = 3, actionCount = 6).let { base ->
            base.copy(actionCards = List(30) { i -> base.actionCards[i % base.actionCards.size] })
        }
        val layout = computeDeckImageLayout(s, SkiaTextMeasurer(bold = true), DECK_DESKTOP_CANVAS_WIDTH_PX)
        assertEquals(3, layout.roleSlots.size)
        assertEquals(30, layout.actionSlots.size)
        assertTrue(layout.emptySlots.isEmpty(), "满编不应出现虚线空位")
    }
}