// 关于/文档中心「说明」限流提示闸门（2026-12-19 晚；2026-12-20 文档中心改造收口）：
// 原单一大对话框（AboutDialog/AboutScreen 长文）已删除，说明正文拆为三语 HTML 文档；
// 公开接口每日 30 次限流提示必须保留在三语 HTML 里，旧正文 keys 已清理，且不得新增设置行/入口。

package com.gigi.tcg.ui.about

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutRateLimitGateTest {

    @Test
    fun `旧关于页长文与旧正文 keys 已清理 只留文档中心一套内容`() {
        val aboutScreen = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/about/AboutScreen.kt")
        assertFalse("旧 AboutScreen 长文应已删除: ${aboutScreen.path}", aboutScreen.exists())
        val aboutDialog = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/dialogs/about/AboutDialog.kt")
        assertFalse("旧 AboutDialog 应已删除: ${aboutDialog.path}", aboutDialog.exists())
        val strings = File("../shared/src/commonMain/composeResources/values/strings.xml").readText()
        assertFalse("旧正文 key about_data_bullet_rate_limit 应已清理", strings.contains("about_data_bullet_rate_limit"))
        assertFalse("旧正文 key about_section_data 应已清理", strings.contains("about_section_data"))
        // 不得新增限流设置行入口
        val docsDir = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/docs")
        docsDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            val text = it.readText()
            assertFalse("不得新增限流设置行入口", text.contains("rate_limit_entry") || text.contains("RateLimitEntryRow"))
        }
    }

    @Test
    fun `三语文档 HTML 均含每日 30 次限流提示`() {
        val locales = listOf("zh", "en", "zh-rTW")
        locales.forEach { locale ->
            val file = File(
                "../shared/src/commonMain/composeResources/files/docs/$locale/04-data.html",
            )
            assertTrue("文档缺失: $file", file.isFile)
            val html = file.readText()
            assertTrue("[$locale] 限流提示必须含 30", html.contains("30"))
            assertTrue("[$locale] 必须保留限流/次日恢复语义", html.contains("次日恢复") || html.contains("next day") || html.contains("次日"))
        }
    }
}