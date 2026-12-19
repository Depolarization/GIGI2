// 2026-12-16 六轮：排行榜材料重排的源码闸门（对真实源码做文本断言，防后人改回去）。
//
// 用户这一轮拍板的三件事，全部落成断言：
//   ① 榜行 UID == 当前活跃账号 UID ⇒ 整行 `primary` 12% 满宽底色（不是内缩条、不是圆角块）；
//   ② 积分必须独占行尾（不再和 UID 拼成「分数 · UID」）；
//   ③ 榜内不显示段位（段位推不出来，也没有信息量）；
// 另加一条本轮补充：行间 1dp 分隔线，起点与信息列对齐。
package com.gigi.tcg.ui.screens.rank

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankRowMaterialGateTest {

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/rank/RankRoute.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    /** 去注释后的 RankRow 函数体（注释里提到段位/旧写法不算实现） */
    private fun rankRowBody(): String {
        val start = src.indexOf("private fun RankRow(")
        assertTrue("找不到 RankRow 函数", start >= 0)
        val end = src.indexOf("\n}", start)
        assertTrue("RankRow 函数体未闭合", end > start)
        return src.substring(start, end)
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    @Test
    fun `本人行用主题色满宽铺底`() {
        val body = rankRowBody()
        val alpha = Regex("""private const val SELF_ROW_ALPHA = ([\d.]+)f""").find(src)
        assertEquals("本人行底色必须是 primary 的 0.12（Arco 2026-10-19 裁决值）", "0.12", alpha?.groupValues?.get(1))
        assertTrue("本人行底色必须走 drawBehind 自绘", body.contains("drawBehind"))
        assertTrue(
            "底色必须是 scheme.primary.copy(alpha = SELF_ROW_ALPHA)",
            body.contains("scheme.primary.copy(alpha = SELF_ROW_ALPHA)"),
        )
        // 满宽：drawBehind 必须排在行内 padding 之前（排在后面就会被内边距缩进）
        val drawAt = body.indexOf("drawBehind")
        val padAt = body.indexOf(".padding(start = RANK_COLUMN_START_DP.dp")
        assertTrue("找不到行内 padding", padAt > 0)
        assertTrue("drawBehind 必须在 padding 之前（否则底色被内缩，不是满宽）", drawAt in 0 until padAt)
        assertFalse("本人行不许加左侧竖条", body.contains("width(3.dp)"))
    }

    @Test
    fun `积分独占行尾且不再与 UID 拼接`() {
        val body = rankRowBody()
        assertFalse("不许再出现「分数 · UID」拼接", body.contains("append(\" · \")"))
        val uidTextAt = body.indexOf("text = uid,")
        val scoreTextAt = body.indexOf("text = \"\$score\",")
        assertTrue("找不到积分 Text", scoreTextAt > 0)
        assertTrue("积分必须排在 UID 之后（即信息列之外的行尾）", scoreTextAt > uidTextAt)
        assertTrue("积分要 SemiBold 强调", body.contains("fontWeight = FontWeight.SemiBold"))
        assertTrue(
            "2026-12-16 七轮：积分要等宽字体（与卡牌统计数值列同口径），跨行逐位比对",
            body.contains("style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace)"),
        )
        assertTrue(
            "本人行的积分转主题色，其余用 onSurface",
            body.contains("color = if (isSelf) scheme.primary else scheme.onSurface"),
        )
    }

    @Test
    fun `榜内不显示段位`() {
        val body = rankRowBody()
        listOf("tierLabel(", "TierStars", "RankBadge", "段位").forEach { banned ->
            assertFalse("榜行不得出现段位相关渲染：$banned", body.contains(banned))
        }
    }

    @Test
    fun `行间一条内缩细线且末行不画`() {
        val body = rankRowBody()
        assertTrue("必须有 HorizontalDivider", body.contains("HorizontalDivider("))
        assertTrue("分隔线必须受 isLast 保护", body.contains("if (!isLast)"))
        val inset = Regex("""private const val RANK_DIVIDER_INSET_DP = (\d+)""").find(src)
        assertEquals("分隔线起点 = 8 + 40 + 8 + 44 + 16 = 116dp", "116", inset?.groupValues?.get(1))
        assertTrue("1dp 极细线", body.contains("thickness = 1.dp"))
    }

    @Test
    fun `本人判定取会话 UID 与榜行 UID 比较`() {
        assertTrue("RankRoute 必须收集会话 UID", src.contains("container.sessionUid.collectAsStateWithLifecycle()"))
        assertTrue(
            "本人行判定必须是 selfUid != null && uidOf(hit.info) == selfUid",
            src.contains("isSelf = selfUid != null && uidOf(hit.info) == selfUid"),
        )
        // 长按复制 UID 的语义不能丢（与首页列表一致）
        assertTrue("长按仍要复制 UID", rankRowBody().contains("onLongClick = {"))
        assertTrue("复制入口仍在", rankRowBody().contains("copyToClipboard(uid)"))
    }
}