// 2026-12-19 方向三：详情技能图标近方形比例闸门（对真实源码做文本断言，防后人改回横版 Fit）。
// 口径：图标节点为 56dp 方形 + Crop 裁边；不允许 16:9 横版、不允许 Fit 留白。
package com.gigi.tcg.ui.screens.carddetail

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardIconAspectGateTest {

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
    fun `icon node is near-square with Crop scale`() {
        val body = skillIconBody()
        assertTrue("图标节点必须是 56dp 近方形", body.contains(".size(SKILL_ICON_SIZE)"))
        assertTrue("图标必须 Crop 裁边", body.contains("contentScale = ContentScale.Crop"))
        assertFalse("图标节点不再允许 16:9 横版比例", body.contains(".aspectRatio(16f / 9f)"))
        assertFalse("图标节点不再允许 Fit 留白", body.contains("ContentScale.Fit"))
    }
}
