// P0 回归：页眉「徽章 × 右上角日期」叠压缺陷的纯几何单测。
//
// 不渲染 Skia Surface：直接调用 desktopMain 抽出的 internal 纯函数
// [resolveHeaderBadgeAndDate]，宽度测量用「字符数 × 固定宽」假测量注入。
// 守三件事：
//   ① 1080 / 750 两档下日期矩形都不与任何徽章矩形相交（留 8px 净距）；
//   ② 日期矩形落在页眉块内（bottom ≤ headerBottom）；
//   ③ 无徽章 / 短徽章不越右列时，日期顶保持 logo 下方默认位 155，像素逐位不变。

package com.gigi.tcg.export.stats

import com.gigi.tcg.ui.export.DATE_BELOW_LOGO_GAP_PX
import com.gigi.tcg.ui.export.DATE_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.HEADER_TOP_PADDING_PX
import com.gigi.tcg.ui.export.LEVEL_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.LEVEL_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.LOGO_HEIGHT_PX
import com.gigi.tcg.ui.export.LOGO_RIGHT_INSET_PX
import com.gigi.tcg.ui.export.LOGO_TOP_PX
import com.gigi.tcg.ui.export.NICKNAME_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.NICKNAME_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.NICKNAME_TOP_MARGIN_PX
import com.gigi.tcg.ui.export.PAGE_MARGIN_PX
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.computeHeaderBlockHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatsHeaderDateNoOverlapTest {

    /** 假测量：每字符固定宽（CJK/拉丁不分，只用于几何判定，不比对真实墨迹宽） */
    companion object {
        const val FAKE_CHAR_WIDTH_PX = 14f
        const val DEFAULT_DATE_TOP_PX = LOGO_TOP_PX + LOGO_HEIGHT_PX + DATE_BELOW_LOGO_GAP_PX

        /** 真实账户量级的日期样本（常量必须在 companion 或顶层） */
        const val REAL_DATE = "2026-12-12"
    }

    private fun fakeWidth(text: String): Float = text.length * FAKE_CHAR_WIDTH_PX

    private fun spec(badges: List<String>, date: String?): TableSpec = TableSpec(
        title = "角色牌数据",
        nickname = "Oscuro - 261958214",
        levelText = "牌手等级 10",
        badges = badges,
        columns = emptyList(),
        rows = emptyList(),
        exportDateText = date,
    )

    /** 与渲染器同一口径：昵称行 → 等级行 → 徽章行 起点 y */
    private fun badgeRowTopStart(): Float =
        (HEADER_TOP_PADDING_PX + NICKNAME_TOP_MARGIN_PX +
            NICKNAME_LINE_HEIGHT_PX + NICKNAME_BOTTOM_MARGIN_PX +
            LEVEL_LINE_HEIGHT_PX + LEVEL_BOTTOM_MARGIN_PX).toFloat()

    private fun resolve(canvasWidth: Int, badges: List<String>, date: String?) =
        resolveHeaderBadgeAndDate(
            badges = badges,
            dateText = date,
            canvasWidthPx = canvasWidth,
            headerBottom = computeHeaderBlockHeight(spec(badges, date)).toFloat(),
            badgeRowTopStart = badgeRowTopStart(),
            badgeTextWidth = ::fakeWidth,
            dateTextWidth = ::fakeWidth,
        )

    /** 真实账户量级：4 枚胶囊（含「胜率 56.2%」）+ 长昵称 + 长日期 */
    private val realBadges = listOf(
        "角色牌 146/148",
        "行动牌 947/953",
        "共进行 3979 场游戏",
        "胜率 56.2%",
    )

    @Test
    fun `1080 档日期不与任何徽章相交且落在页眉块内`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        val result = resolve(1080, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")

        assertTrue(date.top >= 0f, "日期顶越界：$date")
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")

        result.badgeRects.forEach { badge ->
            assertTrue(
                !date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX),
                "日期与徽章相交：$date vs $badge",
            )
        }
    }

    @Test
    fun `750 档日期不与任何徽章相交且落在页眉块内`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        val result = resolve(750, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")

        assertTrue(date.top >= 0f, "日期顶越界：$date")
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")

        result.badgeRects.forEach { badge ->
            assertTrue(
                !date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX),
                "日期与徽章相交：$date vs $badge",
            )
        }
    }

    @Test
    fun `无徽章时日期顶保持默认 155 且不下移`() {
        val result = resolve(1080, emptyList(), REAL_DATE)
        assertEquals(DEFAULT_DATE_TOP_PX.toFloat(), result.dateTop)
        assertEquals(155f, result.dateTop)
        assertFalse(result.dateMovedDown)
        assertNotNull(result.dateRect)
    }

    @Test
    fun `短徽章不越右列时日期顶保持默认 155`() {
        val shortBadges = listOf("胜率 56.2%", "共 3979 场")
        val result = resolve(1080, shortBadges, REAL_DATE)
        assertEquals(DEFAULT_DATE_TOP_PX.toFloat(), result.dateTop)
        assertFalse(result.dateMovedDown)
        result.badgeRects.forEach { badge ->
            assertFalse(result.dateRect!!.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX))
        }
    }

    // ===== 强制碰撞（真实字重）：上面几条用 14px/字 的假测量，四枚真实徽章只到 ~808px、
    // 与日期左缘（~892）并不相交，等于只测了「无碰撞时不动」。下面按 CJK 25px / ASCII 13px
    // 的近似真实字重（数字与中文混排）重算，四枚真实徽章会压到日期列，必须走修复分支。 =====

    /** 近似真实字重：中文 25px、ASCII/数字 13px、空白 6px（1080 档实测穿 CJK 26~27px，取略保守的 25px） */
    private fun realWeightWidth(text: String): Float = text.sumOf { ch ->
        when {
            ch.isWhitespace() -> 6.0
            ch.code in 0x2E80..0x9FFF -> 25.0
            else -> 13.0
        }
    }.toFloat()

    private fun resolveRealWeight(canvasWidth: Int, badges: List<String>, date: String?) =
        resolveHeaderBadgeAndDate(
            badges = badges,
            dateText = date,
            canvasWidthPx = canvasWidth,
            headerBottom = computeHeaderBlockHeight(spec(badges, date)).toFloat(),
            badgeRowTopStart = badgeRowTopStart(),
            badgeTextWidth = ::realWeightWidth,
            dateTextWidth = ::realWeightWidth,
        )

    /** 前置条件：默认位（logo 下方 155）下日期确实与某枚徽章相交——不成立就说明样本没触发缺陷 */
    private fun assertDefaultPositionWouldCollide(badges: List<String>, date: String, canvasWidth: Int) {
        val defaultLayout = layoutBadges(
            badges = badges,
            textWidth = ::realWeightWidth,
            left = PAGE_MARGIN_PX.toFloat(),
            contentRight = (canvasWidth - PAGE_MARGIN_PX).toFloat(),
            rowTopStart = badgeRowTopStart(),
        )
        val logoRight = (canvasWidth - LOGO_RIGHT_INSET_PX).toFloat()
        val dateLeft = logoRight - realWeightWidth(date)
        val dateDefault = HeaderRect(
            dateLeft, DEFAULT_DATE_TOP_PX.toFloat(), logoRight, DEFAULT_DATE_TOP_PX + DATE_TEXT_SIZE_PX,
        )
        val colliding = defaultLayout.rects.filter { it.collidesWith(dateDefault, HEADER_DATE_BADGE_GAP_PX) }
        assertTrue(
            colliding.isNotEmpty(),
            "样本本身不触发缺陷：日期 $dateDefault 与 ${defaultLayout.rects.size} 枚徽章均不相交",
        )
    }

    @Test
    fun `真实字重四枚徽章 1080 档触发修复且日期落在页眉块内`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        assertDefaultPositionWouldCollide(realBadges, REAL_DATE, 1080)

        val result = resolveRealWeight(1080, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")

        // 必须走修复分支（下移 或 徽章提前换行），不能停留在「默认位、与徽章相交」的旧行为
        assertTrue(
            result.dateMovedDown || result.earlyWrapped,
            "真实字重下必须触发碰撞处理：movedDown=${result.dateMovedDown} earlyWrapped=${result.earlyWrapped}",
        )
        // 结论不变式：日期与任何徽章都不相交，且完整落在页眉块内（不被分区标题带压住/裁切）
        result.badgeRects.forEach { badge ->
            assertFalse(date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX), "日期与徽章相交：$date vs $badge")
        }
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")

        // 走「下移」分支时，位置必须精确等于「相交徽章最底 + 8px」
        if (result.dateMovedDown && !result.earlyWrapped) {
            val collidingAtDefault = result.badgeRects.filter { rect ->
                rect.bottom > DEFAULT_DATE_TOP_PX.toFloat() && rect.top < DEFAULT_DATE_TOP_PX + DATE_TEXT_SIZE_PX
            }
            assertTrue(collidingAtDefault.isNotEmpty(), "下移分支必须能找到相交的徽章")
            assertEquals(
                collidingAtDefault.maxOf { it.bottom } + HEADER_DATE_BADGE_GAP_PX,
                date.top,
                "日期顶应等于相交徽章最底 + ${HEADER_DATE_BADGE_GAP_PX}px",
            )
        }
    }

    @Test
    fun `真实字重 750 档同样不叠压且日期不越页眉块`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        val result = resolveRealWeight(750, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")
        result.badgeRects.forEach { badge ->
            assertFalse(date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX), "750 档日期与徽章相交：$date vs $badge")
        }
        assertTrue(date.bottom <= headerBottom, "750 档日期底越过页眉块：$date vs headerBottom=$headerBottom")
    }

    @Test
    fun `极端超宽单枚徽章 已知局限 不崩溃且日期不越页眉块`() {
        // 已知局限（报告 §8 S1 遗留风险）：单枚徽章宽过「日期左缘 − 8」时，提前换行也放不进左列，
        // 会与日期残余相交，且 badgeFlowY 可能越过固定 headerBlock=240。这里只锁三件事：
        // 不抛异常、日期矩形仍存在、日期底仍被钳在页眉块内（不压到分区标题带/不被画布裁掉）。
        val huge = List(4) { "超长徽章文案用于触发兜底换行分支第${it}枚" }
        val headerBottom = computeHeaderBlockHeight(spec(huge, REAL_DATE)).toFloat()
        val result = resolveRealWeight(1080, huge, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")
        assertEquals(4, result.badgeRects.size, "每枚徽章都必须有矩形（不丢枚）")
        assertTrue(date.top >= 0f, "日期顶越出画布：$date")
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")
        assertTrue(result.earlyWrapped || result.dateMovedDown, "必须进入碰撞处理分支")
    }
}
