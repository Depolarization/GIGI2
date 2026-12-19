// 2026-12-19 方向三：详情技能图标水波纹收口闸门（对真实源码做文本断言，防后人把 clip 挪到 clickable 之后）。
// 报告 §5.3 / §9.3：Modifier 链上 clip 必须先于 clickable，且 clickable 显式带 indication。
package com.gigi.tcg.ui.screens.carddetail

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class RippleShapeGateTest {

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/CardSkillCard.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    /** 剥掉注释后的 SkillIcon 函数体（注释里提到旧写法不算实现） */
    private fun skillIconBody(): String {
        val start = src.indexOf("private fun SkillIcon(")
        assertTrue("找不到 SkillIcon 函数", start >= 0)
        val end = src.indexOf("\n}", start)
        assertTrue("SkillIcon 函数体未闭合", end > start)
        return src.substring(start, end)
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    @Test
    fun `clip precedes clickable and clickable carries ripple indication`() {
        val body = skillIconBody()
        val clipAt = body.indexOf(".clip(")
        val clickAt = body.indexOf(".clickable(")
        assertTrue("找不到 clip 节点", clipAt >= 0)
        assertTrue("找不到 clickable 节点", clickAt >= 0)
        // 顺序反了涟漪层就在 clip 之外，不受圆角裁切、四角溢出（报告 §5.3 根因）
        assertTrue("clip 必须先于 clickable", clipAt < clickAt)
        assertTrue("clickable 必须显式带 indication", body.contains("indication ="))
        assertTrue("indication 必须是 material3 ripple", body.contains("ripple("))
    }
}
