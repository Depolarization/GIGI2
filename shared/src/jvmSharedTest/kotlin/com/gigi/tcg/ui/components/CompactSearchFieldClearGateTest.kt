// 2026-12-19 方案 D：CompactSearchField 清空按钮闸门。
// 对真实源码做文本断言，锁死：BasicTextField 结构、48dp 触控槽、24dp 圆底 + 16dp ×、
// clip 先于 clickable 且带 ripple indication、常驻占位 alpha 淡出 + 空态不可点。
// 口径照抄 RippleShapeGateTest / DesktopShellGateTest：工作目录 = shared 模块根，剥注释后断言符号存在或不存在。

package com.gigi.tcg.ui.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactSearchFieldClearGateTest {

    /** 未剥注释的原文（按位置切段用） */
    private val raw: String by lazy {
        val file = File("src/commonMain/kotlin/com/gigi/tcg/ui/components/CompactSearchField.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    /** 剥掉注释后的源码（符号存在性断言用，注释里提到旧写法不算实现） */
    private val src: String by lazy {
        raw
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    /** 右侧清空槽位段（第二个 48dp 槽位起，到文件尾），避免把胶囊外层 Row 的 clip 算进顺序断言 */
    private fun clearSlotBody(): String {
        val first = raw.indexOf(".size(48.dp)")
        assertTrue("找不到左槽 48dp", first >= 0)
        val second = raw.indexOf(".size(48.dp)", first + 1)
        assertTrue("找不到右槽 48dp", second >= 0)
        return raw.substring(second)
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    @Test
    fun `keeps BasicTextField and never OutlinedTextField or TextField`() {
        assertTrue("必须保持 BasicTextField", src.contains("BasicTextField("))
        assertFalse("禁止改用 OutlinedTextField", src.contains("OutlinedTextField("))
        // \b 边界：BasicTextField 内部 T 前是 c（同为词字符），不会命中；裸 TextField( 才命中
        assertFalse(
            "禁止改用裸 TextField（BasicTextField 不算）",
            Regex("\\bTextField\\(").containsMatchIn(src),
        )
        assertFalse("清空槽不得再挂 IconButton", src.contains("IconButton("))
    }

    @Test
    fun `clear slot clip precedes clickable and clickable carries ripple indication`() {
        val body = clearSlotBody()
        val clipAt = body.indexOf(".clip(")
        val clickAt = body.indexOf(".clickable(")
        assertTrue("右槽找不到 clip 节点", clipAt >= 0)
        assertTrue("右槽找不到 clickable 节点", clickAt >= 0)
        // 顺序反了涟漪层就在 clip 之外，不受圆形裁切、四角溢出（指南 §4.5 水波纹）
        assertTrue("右槽 clip 必须先于 clickable", clipAt < clickAt)
        assertTrue("clickable 必须显式带 indication", body.contains("indication ="))
        assertTrue("indication 必须是 material3 ripple", body.contains("ripple("))
    }

    @Test
    fun `fixed 48dp touch slot and no flattened 36dp width`() {
        // 左右槽位各 48dp（48dp 触控槽位，不再 width(36.dp) 压扁）
        assertTrue("左槽必须 size(48.dp)", src.contains(".size(48.dp)"))
        assertTrue(
            "48dp 槽位至少左右各一处",
            src.split(".size(48.dp)").size - 1 >= 2,
        )
        assertFalse("不得再出现 width(36.dp) 压扁槽位", src.contains("width(36.dp)"))
        assertFalse("不得再出现 36.dp 旧槽宽", src.contains("36.dp"))
    }

    @Test
    fun `circle 24dp surfaceContainerHighest and close icon 16dp onSurfaceVariant`() {
        val body = clearSlotBody()
        assertTrue("圆底必须 size(24.dp)", body.contains(".size(24.dp)"))
        assertTrue("× 图标必须 size(16.dp)", body.contains(".size(16.dp)"))
        assertTrue("圆底必须用 surfaceContainerHighest", body.contains("surfaceContainerHighest"))
        assertTrue("× 着色必须用 onSurfaceVariant", body.contains("onSurfaceVariant"))
        assertTrue("× 必须是 Icons.Outlined.Close", body.contains("Icons.Outlined.Close"))
    }

    @Test
    fun `resident placeholder alpha fade and empty state disabled`() {
        val body = clearSlotBody()
        // 常驻占位：槽位节点不销毁，alpha 控显隐（空态 alpha=0，不出现占位灰圆）
        assertTrue("必须用 alpha 控占位显隐", body.contains(".alpha("))
        assertTrue("alpha 必须绑定 value.isNotEmpty()", body.contains("alpha(if (value.isNotEmpty())"))
        // 空态不可点：clickable enabled 随非空条件开启
        assertTrue("clickable 必须带 enabled 条件", body.contains("enabled = value.isNotEmpty()"))
        // 空态圆底不可见：alpha 必须写在 background 之前（Compose alpha 只作用于其后的图层，
        // 写在 background 之后只会淡出 Icon、24dp 圆底不透明常驻——真机反馈过的 bug）
        val alphaAt = body.indexOf(".alpha(")
        val bgAt = body.indexOf(".background(")
        assertTrue("右槽找不到 alpha", alphaAt >= 0)
        assertTrue("右槽找不到 background", bgAt >= 0)
        assertTrue("alpha 必须先于 background（空态圆底与叉号整体不可见）", alphaAt < bgAt)
    }
}
