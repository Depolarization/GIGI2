// 卡组图识别纯逻辑单测（合成图案，不依赖网络 / 大夹具）：
// 1) 共享槽位几何与 750 档导出布局数值一致；
// 2) GIGI 固定版式 3+30 全识别；占位空槽跳过；
// 3) 外部版式（6×5 官方样式）行列投影检测 + 全识别。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.data.model.CardsquareBasic
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.ui.export.computeDeckCardGrid
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeckImageRecognitionTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 255): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun pattern(id: Int, w: Int = 80, h: Int = 120): PixelImage {
        val px = IntArray(w * h)
        val r0 = (40 + (id * 53) % 150)
        val g0 = (60 + (id * 97) % 140)
        val b0 = (50 + (id * 29) % 160)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val stripe = ((x / 5 + y / 7 + id) % 4)
                val checker = ((x / 11 + y / 13 + id * 3) % 3)
                val r = (r0 + stripe * 35 + checker * 17).coerceIn(0, 255)
                val g = (g0 + checker * 41 - stripe * 9).coerceIn(0, 255)
                val b = (b0 + stripe * 19 + (x * 255 / w)).coerceIn(0, 255)
                // 中间画一块高对比度方块，让每张卡明显可区分
                val cx = w * 3 / 10 + (id % 5) * 4
                val cy = h * 4 / 10 + (id % 3) * 7
                val isBlock = x in cx..(cx + w / 4) && y in cy..(cy + h / 5)
                px[y * w + x] = argb(
                    if (isBlock) (255 - r0) else r,
                    if (isBlock) (255 - g0) else g,
                    if (isBlock) (255 - b0) else b,
                )
            }
        }
        return PixelImage(w, h, px)
    }

    private fun canvas(width: Int, height: Int, bg: Int): PixelImage =
        PixelImage(width, height, IntArray(width * height) { bg })

    private fun pasteScaled(dst: PixelImage, src: PixelImage, rect: ImageRect) {
        for (y in 0 until rect.height) {
            val sy = (y * src.height / rect.height).coerceIn(0, src.height - 1)
            val dy = rect.top + y
            if (dy !in 0 until dst.height) continue
            for (x in 0 until rect.width) {
                val sx = (x * src.width / rect.width).coerceIn(0, src.width - 1)
                val dx = rect.left + x
                if (dx !in 0 until dst.width) continue
                dst.pixels[dy * dst.width + dx] = src.pixels[sy * src.width + sx]
            }
        }
    }

    private fun fillRect(dst: PixelImage, rect: ImageRect, color: Int) {
        for (y in rect.top until rect.bottom) {
            for (x in rect.left until rect.right) {
                if (x in 0 until dst.width && y in 0 until dst.height) {
                    dst.pixels[y * dst.width + x] = color
                }
            }
        }
    }

    private fun indexed(id: Int, isRole: Boolean, img: PixelImage, name: String): IndexedCard {
        val raw = resampleSlotRgb(img, ImageRect(0, 0, img.width, img.height), SLOT_INSET_RATIO)
        val feature = normalizeFeature(raw)
        val basic = CardsquareBasic(itemId = id, name = name, maxCnt = if (isRole) 1 else 2)
        return if (isRole) {
            IndexedCard(id, name, 1, feature, role = CardsquareRole(basic = basic))
        } else {
            IndexedCard(id, name, 2, feature, action = CardsquareActionCard(basic = basic))
        }
    }

    @Test
    fun `750 档槽位几何与导出口径一致`() {
        val grid = computeDeckCardGrid(750, 3, 30)
        assertEquals(listOf(181, 315, 449), grid.roleSlots.map { it.xPx })
        assertTrue(grid.roleSlots.all { it.yPx == 64 && it.widthPx == 120 && it.heightPx == 200 })
        assertEquals(listOf(52, 162, 272, 382, 492, 602), grid.actionSlots.take(6).map { it.xPx })
        assertTrue(grid.actionSlots.all { it.widthPx == 96 && it.heightPx == 160 })
        assertEquals(listOf(360, 534, 708, 882, 1056), grid.actionSlots.filterIndexed { i, _ -> i % 6 == 0 }.map { it.yPx })
    }

    @Test
    fun `GIGI 固定版式识别 3 角色与 30 行动牌`() {
        val roleImgs = (0 until 3).map { pattern(100 + it) }
        val actionImgs = (0 until 10).map { pattern(200 + it) }
        val roles = roleImgs.mapIndexed { i, img -> indexed(1000 + i, true, img, "角色$i") }
        val actions = actionImgs.mapIndexed { i, img -> indexed(2000 + i, false, img, "行动牌$i") }
        val index = DeckFeatureIndex(roles, actions)

        val image = canvas(750, 1336, argb(232, 226, 218))
        val grid = computeDeckCardGrid(750, 3, 30)
        val expectedRoles = mutableListOf<Int>()
        val expectedActions = mutableListOf<Int>()
        grid.roleSlots.forEachIndexed { i, slot ->
            val rect = ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx)
            pasteScaled(image, roleImgs[i], rect)
            expectedRoles += 1000 + i
        }
        grid.actionSlots.forEachIndexed { i, slot ->
            val idx = i / 2 % actionImgs.size
            val rect = ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx)
            pasteScaled(image, actionImgs[idx], rect)
            expectedActions += 2000 + idx
        }

        val run = assertNotNull(recognizeDeckImage(image, index))
        assertEquals(DeckLayoutKind.GigiFixed, run.layout.kind)
        assertEquals(expectedRoles, run.roles.map { it.indexed.id })
        assertEquals(expectedActions, run.actions.map { it.indexed.id })
        assertEquals(0, run.lowConfidenceCount)
        assertEquals(0, run.unresolvedCount)
    }

    @Test
    fun `GIGI 导出图空槽占位不参与匹配并计为未识别`() {
        val roleImgs = (0 until 3).map { pattern(300 + it) }
        val actionImgs = (0 until 8).map { pattern(400 + it) }
        val index = DeckFeatureIndex(
            roles = roleImgs.mapIndexed { i, img -> indexed(1100 + i, true, img, "角色$i") },
            actions = actionImgs.mapIndexed { i, img -> indexed(2100 + i, false, img, "行动牌$i") },
        )
        val image = canvas(750, 1336, argb(232, 226, 218))
        val grid = computeDeckCardGrid(750, 3, 30)
        val placeholder = argb(233, 224, 205)
        grid.roleSlots.forEachIndexed { i, slot ->
            if (i < 2) {
                val rect = ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx)
                pasteScaled(image, roleImgs[i], rect)
            }
        }
        grid.actionSlots.forEachIndexed { i, slot ->
            val rect = ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx)
            if (i < 28) {
                pasteScaled(image, actionImgs[i % actionImgs.size], rect)
            } else {
                fillRect(image, rect, placeholder)
            }
        }

        val run = assertNotNull(recognizeDeckImage(image, index))
        assertEquals(2, run.roles.size)
        assertEquals(28, run.actions.size)
        assertEquals(1 + 2, run.unresolvedCount)
    }

    @Test
    fun `外部版式投影检测可识别 6x5 网格`() {
        val roleImgs = (0 until 3).map { pattern(500 + it) }
        val actionImgs = (0 until 10).map { pattern(600 + it) }
        val index = DeckFeatureIndex(
            roles = roleImgs.mapIndexed { i, img -> indexed(1200 + i, true, img, "角色$i") },
            actions = actionImgs.mapIndexed { i, img -> indexed(2200 + i, false, img, "行动牌$i") },
        )
        val bg = argb(238, 234, 228)
        val image = canvas(1080, 1467, bg)
        // 近似官方导出样式：3 角色一行 + 6×5 行动牌
        val roleRects = listOf(
            ImageRect(312, 156, 448, 376),
            ImageRect(460, 156, 588, 376),
            ImageRect(604, 156, 736, 376),
        )
        val actionRects = ArrayList<ImageRect>()
        val rowYs = listOf(464, 624, 784, 944, 1104)
        val colXs = listOf(224, 328, 428, 532, 636, 736)
        val colWs = listOf(88, 88, 92, 88, 88, 92)
        for (y0 in rowYs) {
            for ((j, x0) in colXs.withIndex()) {
                actionRects += ImageRect(x0, y0, x0 + colWs[j], y0 + 140)
            }
        }
        roleRects.forEachIndexed { i, r -> pasteScaled(image, roleImgs[i], r) }
        actionRects.forEachIndexed { i, r -> pasteScaled(image, actionImgs[(i / 2) % actionImgs.size], r) }

        val layout = assertNotNull(detectExternalLayout(image))
        assertEquals(DeckLayoutKind.ExternalGrid, layout.kind)
        assertEquals(3, layout.roleSlots.size)
        assertEquals(30, layout.actionSlots.size)

        val run = assertNotNull(recognizeDeckImage(image, index))
        assertEquals(DeckLayoutKind.ExternalGrid, run.layout.kind)
        assertEquals(listOf(1200, 1201, 1202), run.roles.map { it.indexed.id })
        assertEquals(
            actionRects.indices.map { 2200 + (it / 2) % actionImgs.size },
            run.actions.map { it.indexed.id },
        )
        assertEquals(0, run.unresolvedCount)
    }

    @Test
    fun `纯色图检不出卡组且不误识别`() {
        val index = DeckFeatureIndex(
            roles = listOf(indexed(1, true, pattern(1), "角色")),
            actions = listOf(indexed(2, false, pattern(2), "行动牌")),
        )
        val blank = canvas(1080, 1467, argb(245, 245, 245))
        assertNull(detectExternalLayout(blank))
        val run = recognizeDeckImage(blank, index)
        assertTrue(run == null || (run.roles.isEmpty() && run.actions.isEmpty()))
    }
}