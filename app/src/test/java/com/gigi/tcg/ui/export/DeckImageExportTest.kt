// 卡组导出图严格对齐《嘟嘟bot卡组图绘制原理报告》的回归锁（纯 JVM，无 Robolectric）。
// 锁：① 画布/槽位/标题几何；② 3+30 槽位与有效/无效牌顺序；③ 卡框 cid 3300 规则；
// ④ 官方素材尺寸与无多余绘制（页脚/空位/占位文字/品牌行/PNG 输出）。
package com.gigi.tcg.ui.export

import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.sourceText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckImageExportTest {

    private val fakeMeasurer = TextMeasurer { text, textSizePx ->
        text.sumOf { c -> if (c.code >= 0x2E80) textSizePx.toDouble() else textSizePx * 0.55 }.toFloat()
    }

    private fun spec() = buildDeckImageSpec(
        deck = GcgDeck(
            id = 1,
            name = "胡桃行秋速攻",
            avatarCards = listOf(
                GcgDeckCard(id = 1407, name = "胡桃", image = "https://cdn/role0.png", num = 1),
                GcgDeckCard(id = 1408, name = "行秋", image = "https://cdn/role1.png", num = 1),
                GcgDeckCard(id = 1409, name = "重云", image = "https://cdn/role2.png", num = 1),
            ),
            actionCards = List(3) { i ->
                GcgDeckCard(id = 214071 + i * 7, name = "行动$i", image = "https://cdn/action$i.png", num = 10)
            },
        ),
        deckTitle = "胡桃行秋速攻",
        nickname = "Oscuro",
        uid = "261958214",
        dateText = "2026-12-17",
    )

    @Test
    fun canvas_isFixed1200x1630_andDoubaobotGeometry() {
        assertEquals(1200, DECK_CANVAS_WIDTH_PX)
        assertEquals(1630, DECK_DESIGN_CANVAS_HEIGHT_PX)
        assertEquals(1200, DECK_EXPORT_WIDTH_PX)
        assertEquals(1630, DECK_EXPORT_HEIGHT_PX)
        assertEquals(1f, DECK_EXPORT_SCALE)

        val layout = computeDeckImageLayout(spec(), fakeMeasurer)
        assertEquals(1200, layout.widthPx)
        assertEquals(1630, layout.heightPx)
        assertEquals(1f, layout.scale)
        assertEquals(122, layout.roleLabelTopPx)
        assertEquals(461, layout.actionLabelTopPx)
        assertEquals(30, layout.sectionTitleTextPx)
        assertEquals(8, layout.roleCardInnerPaddingPx)
        assertEquals(6, layout.actionCardInnerPaddingPx)

        assertEquals(listOf(350, 512, 674), layout.roleSlots.map { it.xPx })
        assertTrue(layout.roleSlots.all { it.yPx == 176 && it.widthPx == 144 && it.heightPx == 240 })
        assertEquals(listOf(251, 365, 479, 593, 707, 821), layout.actionSlots.take(6).map { it.xPx })
        assertTrue(layout.actionSlots.all { it.widthPx == 96 && it.heightPx == 160 })
        assertEquals(listOf(519, 697, 875, 1053, 1231), layout.actionSlots.filterIndexed { i, _ -> i % 6 == 0 }.map { it.yPx })
        assertEquals(251, layout.actionSlots.minOf { it.xPx })
        assertEquals(917, layout.actionSlots.maxOf { it.xPx + it.widthPx })
        assertEquals(584, layout.roleSlots.first().xPx + (layout.roleSlots.last().xPx + layout.roleSlots.last().widthPx - layout.roleSlots.first().xPx) / 2)
    }

    @Test
    fun layout_alwaysHasThreePlusThirtySlots_evenWhenDeckIncomplete() {
        val layout = computeDeckImageLayout(spec(), fakeMeasurer)
        assertEquals(3, layout.roleSlots.size)
        assertEquals(30, layout.actionSlots.size)
        val innerRole = deckCardInnerRect(layout.roleSlots.first(), layout.roleCardInnerPaddingPx)
        assertEquals(DeckCardSlot(358, 184, 128, 224), innerRole)
        val innerAction = deckCardInnerRect(layout.actionSlots.first(), layout.actionCardInnerPaddingPx)
        assertEquals(DeckCardSlot(257, 525, 84, 148), innerAction)
    }

    @Test
    fun buildSpec_normalizesRolesTo3_andValidActionsSortedThenPlaceholders() {
        val deck = GcgDeck(
            id = 1,
            name = "缺牌测试",
            avatarCards = listOf(
                GcgDeckCard(id = 1407, name = "胡桃", image = "u0", num = 1),
                // 无效角色（ID 位数 < 4）留在原槽位变成占位
                GcgDeckCard(id = 12, name = "无效角色", image = "u1", num = 1),
            ),
            actionCards = listOf(
                GcgDeckCard(id = 214090, name = "后", image = "u2", num = 1),
                GcgDeckCard(id = 123, name = "无效行动", image = "u3", num = 1),
                GcgDeckCard(id = 214050, name = "前", image = "u4", num = 2),
            ),
        )
        val s = buildDeckImageSpec(deck, "缺牌测试", null, null, "")
        assertEquals(3, s.roleCards.size)
        assertEquals(1407L, s.roleCards[0].cardId)
        assertEquals("无效角色留在原槽位并占位", null, s.roleCards[1].cardId)
        assertEquals("缺失角色补占位", null, s.roleCards[2].cardId)
        assertEquals(30, s.actionCards.size)
        assertEquals(listOf(214050L, 214050L, 214090L), s.actionCards.take(3).map { it.cardId })
        assertTrue("其余 27 格为占位", s.actionCards.drop(3).all { it.cardId == null })
    }

    @Test
    fun validAndEsotericCardIdRules() {
        assertTrue(isValidRoleCardId(1407L))
        assertFalse(isValidRoleCardId(999L))
        assertFalse(isValidRoleCardId(null))
        assertTrue(isValidActionCardId(214071L))
        assertFalse(isValidActionCardId(12345L))
        assertFalse(isValidActionCardId(null))
        assertTrue(usesEsotericFrame(330001L))
        assertFalse(usesEsotericFrame(214071L))
        assertFalse(usesEsotericFrame(null))
    }

    @Test
    fun officialAssetsMatchReportDimensions() {
        assertEquals(1200 to 1630, pngSize(File("src/main/res/drawable-nodpi/v38_deck_bg.png")))
        assertEquals(280 to 480, pngSize(File("src/main/res/drawable-nodpi/v38_deck_placeholder.png")))
        assertEquals(192 to 330, pngSize(File("src/main/res/drawable-nodpi/v38_deck_frame_normal.png")))
        assertEquals(192 to 330, pngSize(File("src/main/res/drawable-nodpi/v38_deck_frame_esoteric.png")))
        assertEquals(219 to 170, pngSize(File("src/main/res/drawable-nodpi/v38_deck_logo.png")))
        assertEquals(192 to 330, pngSize(File("src/main/res/drawable-nodpi/v38_deck_frame_gold.png")))
        assertEquals(192 to 330, pngSize(File("src/main/res/drawable-nodpi/v38_deck_frame_diamond.png")))
        assertEquals(1200 to 1630, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_bg.png")))
        assertEquals(280 to 480, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_placeholder.png")))
        assertEquals(192 to 330, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_frame_normal.png")))
        assertEquals(192 to 330, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_frame_esoteric.png")))
        assertEquals(219 to 170, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_logo.png")))
        assertEquals(192 to 330, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_frame_gold.png")))
        assertEquals(192 to 330, pngSize(File("../shared/src/desktopMain/resources/export_assets/deck_frame_diamond.png")))
    }

    @Test
    fun androidRenderer_strictlyFollowsReportAndSavesPng() {
        val src = sourceText("src/main/java/com/gigi/tcg/ui/export/DeckImageRenderer.kt")
            .lines().filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") }.joinToString("\n")
        assertTrue("读取官方 PhotoBg 原图 PNG 直通道解码", src.contains("R.drawable.v38_deck_bg") && src.contains("DeckPngCodec.decode"))
        assertTrue("两行标题共用「出战阵容」宽度", src.contains("paint.measureText(spec.roleLabel)") && src.contains("canvas.drawText(spec.roleLabel, titleX") && src.contains("canvas.drawText(spec.actionLabel, titleX"))
        assertTrue("整图走软件合成器（Pillow 同口径缩放/合成）", src.contains("renderDeckRgba(spec, layout, assets, roleImages, actionImages, titleMask, footerMask)"))
        assertTrue("底部账号文本 UID/昵称", src.contains("deckFooterLines(spec.authorText, spec.uid)") && src.contains("DECK_FOOTER_LEFT_PX") && src.contains("DECK_FOOTER_UID_TOP_PX"))
        assertTrue("UID 与昵称同字号且关闭伪粗体", DECK_FOOTER_UID_TEXT_PX == DECK_FOOTER_NAME_TEXT_PX && src.contains("isFakeBoldText = false"))
        assertFalse("不得再开启伪粗体", src.contains("isFakeBoldText = true"))
        assertTrue("右下官方原神 logo", src.contains("R.drawable.v38_deck_logo"))
        assertTrue("卡图优先直解 Coil 磁盘缓存原始 PNG", src.contains("openSnapshot") && src.contains("diskCacheKey"))
        assertTrue("软件编码 PNG 字节并经 saveEncodedImage 落盘", src.contains("DeckPngCodec.encode") && src.contains("saveEncodedImage"))
        assertFalse("不得再让 Canvas 双线性缩放卡面/卡框", src.contains("createScaledBitmap") || src.contains("drawBitmap(step1"))
        assertFalse("不得再画空位虚线", src.contains("emptySlots") || src.contains("DashPathEffect"))
        assertFalse("不得再画占位文字/品牌行", src.contains("drawCardPlaceholder") || src.contains("footerBrandLine"))
        assertFalse("不得再保存 JPEG", src.contains("CompressFormat.JPEG"))
    }

    @Test
    fun sharedSoftwareRenderer_strictlyFollowsPillowReport() {
        val src = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckImageSoftware.kt")
            .lines().filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") }.joinToString("\n")
        assertTrue("有效卡两步缩放：BICUBIC 到槽位 + LANCZOS 到内缩矩形", src.contains("DeckResampleFilter.BICUBIC") && src.contains("DeckResampleFilter.LANCZOS"))
        assertTrue("先预乘再两趟 clip8 取整、反预乘（Pillow 同口径）", src.contains("(r * a + 127) / 255") && src.contains("(pr * 255) / a") && src.contains("FIXED_BITS = 22"))
        assertTrue("22-bit 定点权重向偶数取整、累加后 +0.5 舍入（与 Pillow 逐像素一致）", src.contains("Math.rint(weights[i] * FIXED_ONE)") && src.contains("(value + FIXED_HALF) shr FIXED_BITS"))
        assertTrue("alpha 合成复刻 Pillow AlphaComposite.c 7-bit 精度与 SHIFTFORDIV255", src.contains("PILLOW_PRECISION_BITS = 7") && src.contains("shiftForDiv255") && src.contains("coef1 = (sa.toLong() * 255 * 255 * PILLOW_PRECISION_ONE / outa255).toInt()"))
        assertTrue("角色牌按角色导出档 + cid 选框", src.contains("resolveRoleFrameAsset(face?.frameStyle ?: DeckFrameStyle.Normal, face?.cardId)"))
        assertTrue("行动牌按全局样式 + cid 选框", src.contains("resolveActionFrameAsset(face?.frameStyle ?: DeckFrameStyle.Normal, face?.cardId)"))
        assertTrue("无效卡直接占位图 BICUBIC 贴槽", src.contains("assets.placeholder, slotW, slotH, DeckResampleFilter.BICUBIC"))
        assertTrue("有效卡走共享单卡合框段（BICUBIC → LANCZOS 内缩 → 套框）", src.contains("renderFramedCardRgba(source, frameSource, slotW, slotH, paddingPx)") && src.contains("DeckImageResampler.resize(source, outW, outH, DeckResampleFilter.BICUBIC)") && src.contains("alphaCompositeInto(padded, frameScaled, 0, 0)"))
        assertTrue("PNG 输出为 RGBA 8bit", src.contains("ihdr[9] = 6") && src.contains("ihdr[8] = 8"))
        assertTrue("底部文字按 #E2E2D6 蒙版合成、logo 按素材叠加", src.contains("DECK_COLOR_FOOTER_LIGHT") && src.contains("alphaCompositeInto(canvas, logo, DECK_LOGO_LEFT_PX, DECK_LOGO_TOP_PX)"))
    }

    @Test
    fun desktopRenderer_strictlyFollowsReport() {
        val src = sourceText("../shared/src/desktopMain/kotlin/com/gigi/tcg/export/deck/DeckImage.kt")
            .lines().filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") }.joinToString("\n")
        assertTrue("铺官方 PhotoBg 底图", src.contains("/export_assets/deck_bg.png"))
        assertTrue("两行标题共用「出战阵容」宽度", src.contains("titleFont.measureTextWidth(spec.roleLabel)") && src.contains("canvas.drawString(spec.roleLabel, titleX") && src.contains("canvas.drawString(spec.actionLabel, titleX"))
        assertTrue("整图走共享软件合成器", src.contains("renderDeckRgba(") && src.contains("DeckPngCodec.encode("))
        assertTrue("底部 UID/昵称与右下 logo", src.contains("deckFooterLines(spec.authorText, spec.uid)") && src.contains("DECK_FOOTER_LEFT_PX") && src.contains("/export_assets/deck_logo.png"))
        assertTrue("标题用 Bold 字族", src.contains("pickTypeface(bold = true)"))
        assertTrue("页脚用 Regular 字族", src.contains("pickTypeface(bold = false)"))
        assertFalse("不得再画空位虚线/占位文字/品牌行", src.contains("emptySlots") || src.contains("drawCardPlaceholder") || src.contains("footerBrandLine"))
    }

    @Test
    fun exporterWiring_savesDirectlyWithoutPreviewDialog() {
        val appExport = sourceText("src/main/java/com/gigi/tcg/ui/screens/deckbuilder/DeckExport.kt")
        assertTrue("Android 宿主构造平台会话", appExport.contains("AndroidDeckExportPlatform("))
        assertTrue("宿主直接 prepare 会话", appExport.contains("platform.prepare()"))
        assertTrue("宿主直接 save 落盘", appExport.contains("session.save()"))
        assertTrue("宿主 finally close 会话", appExport.contains("session.close()"))
        assertFalse("宿主不得引用 DeckExportDialog", appExport.contains("DeckExportDialog"))
        assertFalse(appExport.contains("exportDeckImage("))
        val dialogFile = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckExportDialog.kt")
        assertFalse("DeckExportDialog.kt 已删除", dialogFile.exists())
    }

    @Test
    fun baseName_cleansIllegalChars_keepsDate_andEnforcesSixtyBudget() {
        // 非法字符（/ : 等）清洗为下划线，日期后缀原样保留
        assertEquals(
            "组牌器_菈乌玛_哥伦比娅_芙宁娜_2026-12-19",
            deckExportBaseName("组牌器", "菈乌玛/哥伦比娅:芙宁娜", "2026-12-19"),
        )
        // 日期为空时不追加后缀
        assertEquals(
            "组牌器_胡桃",
            deckExportBaseName("组牌器", "胡桃", ""),
        )
        // 60 字总预算：头部预算先扣除日期后缀长度，超长牌名截断，日期后缀保留
        val longName = "牌".repeat(100)
        val base = deckExportBaseName("组牌器", longName, "2026-12-19")
        assertTrue(base.length <= 60)
        assertTrue(base.endsWith("_2026-12-19"))
        val head = base.removeSuffix("_2026-12-19")
        assertTrue(head.length <= 60 - "_2026-12-19".length)
        // 头部空白回落 deck
        assertEquals("deck_2026-12-19", deckExportBaseName("", "   ", "2026-12-19"))
    }

    @Test
    fun feedback_succeedsOrFailsWithChannelAndBlankError() {
        assertEquals("已保存卡组图片到相册", deckExportFeedback(succeeded = true, error = null))
        assertEquals("导出失败：网络中断", deckExportFeedback(succeeded = false, error = "网络中断"))
        assertEquals("导出失败", deckExportFeedback(succeeded = false, error = null))
        assertEquals("导出失败", deckExportFeedback(succeeded = false, error = "   "))
    }

    @Test
    fun characterCardCount_clampsToZeroThree() {
        assertEquals(0, characterCardCount(-1))
        assertEquals(0, characterCardCount(0))
        assertEquals(2, characterCardCount(2))
        assertEquals(3, characterCardCount(3))
        assertEquals(3, characterCardCount(9))
    }

    @Test
    fun actionCards_expandedByCount_missingOrNonPositiveCountsAsOne() {
        val faces = expandActionCardsByCount(
            listOf(
                GcgDeckCard(id = 214050, name = "前", image = "u4", num = 2),
                GcgDeckCard(id = 214090, name = "后", image = "u2", num = null),
                GcgDeckCard(id = 214071, name = "零", image = "u3", num = 0),
                GcgDeckCard(id = 214072, name = "负", image = "u5", num = -3),
            ),
        )
        assertEquals(listOf("u4", "u4", "u2", "u3", "u5"), faces.map { it.imageUrl })
        assertEquals(listOf(214050L, 214050L, 214090L, 214071L, 214072L), faces.map { it.cardId })
        assertEquals(listOf("前", "前", "后", "零", "负"), faces.map { it.name })
    }

    @Test
    fun footerLines_prefersNickname_omitsUid_whenEmptyOrAllBlank() {
        assertEquals(
            listOf("UID:261958214", "Oscuro"),
            deckFooterLines("分享人：Oscuro", "261958214"),
        )
        assertEquals(listOf("Oscuro"), deckFooterLines("分享人：Oscuro", null))
        assertEquals(listOf("Oscuro"), deckFooterLines("Oscuro", "   "))
        assertTrue(deckFooterLines("", null).isEmpty())
        assertTrue(deckFooterLines("   ", "").isEmpty())
    }

    private fun pngSize(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        fun be32(offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
        return be32(16) to be32(20)
    }
}