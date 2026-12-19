// 2026-12-19 收尾轮：天赋牌 / 技能图标下载对话框预览闸门（对真实源码做文本断言）。
// 口径：Icon 分支按原图比例完整展示（Fit，不裁边）；不允许回到 16:9 横版或 Crop 裁边；
// Cover / Avatar 两个非天赋分支的既有比例与形状保持不变。
package com.gigi.tcg.ui.screens.carddetail

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalentPreviewAspectGateTest {

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/MediaDownloadDialog.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    /** 剥掉注释后的某 DownloadPreview 分支块（注释里提到旧写法不算实现） */
    private fun branchBlock(name: String): String {
        val start = src.indexOf("DownloadPreview.$name ->")
        assertTrue("找不到 $name 分支", start >= 0)
        val next = src.indexOf("DownloadPreview.", start + 1)
        val end = if (next > start) next else src.length
        return src.substring(start, end)
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    @Test
    fun `talent icon preview fits whole source without crop`() {
        val icon = branchBlock("Icon")
        assertTrue("图标预览必须按原图完整放入（Fit）", icon.contains("contentScale = ContentScale.Fit"))
        assertFalse("图标预览不得裁边（Crop）", icon.contains("ContentScale.Crop"))
        assertFalse("图标预览不得回到 16:9 横版比例", icon.contains("16f / 9f"))
        assertTrue("图标预览槽位保持近方形（96dp）", icon.contains(".size(ICON_PREVIEW_SIZE)"))
    }

    @Test
    fun `non-talent preview branches keep existing aspect and shape`() {
        val cover = branchBlock("Cover")
        assertTrue("卡面预览保留 7:12 固定比例", cover.contains(".aspectRatio(COVER_ASPECT_RATIO)"))
        assertTrue("卡面预览保持 Fit 完整展示", cover.contains("contentScale = ContentScale.Fit"))

        val avatar = branchBlock("Avatar")
        assertTrue("头像预览保留圆形裁切", avatar.contains(".clip(CircleShape)"))
        assertTrue("头像预览保持 Fit 完整展示", avatar.contains("contentScale = ContentScale.Fit"))
    }
}
