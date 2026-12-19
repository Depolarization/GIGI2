// 关于页「说明」限流提示闸门（2026-12-19 晚）：公开接口每日 30 次限流提示必须出现在
// 「数据与安全」段 bullet 列表里，且六份 strings 同键同值齐备（含 30 这个数字）。

package com.gigi.tcg.ui.about

import com.gigi.tcg.sourceText
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutRateLimitGateTest {

    @Test
    fun `关于页说明包含每日 30 次接口限流提示`() {
        val about = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/about/AboutScreen.kt")
        assertTrue("说明正文必须挂 lead 限流提示 bullet", about.contains("Res.string.about_data_bullet_rate_limit"))
        val dataBlock = about.substringAfter("private val DATA_SOURCE_BULLET_IDS = listOf(").substringBefore(")")
        assertTrue("限流提示须在 DATA_SOURCE_BULLET_IDS 中", dataBlock.contains("about_data_bullet_rate_limit"))
        assertFalse("不得新增设置行/入口", about.contains("rate_limit_entry") || about.contains("RateLimitEntryRow"))
    }

    @Test
    fun `六份 strings 同键同值含每日 30 次限流提示`() {
        val files = listOf(
            "../shared/src/commonMain/composeResources/values/strings.xml",
            "../shared/src/commonMain/composeResources/values-en/strings.xml",
            "../shared/src/commonMain/composeResources/values-zh-rTW/strings.xml",
            "../app/src/main/res/values/strings.xml",
            "../app/src/main/res/values-en/strings.xml",
            "../app/src/main/res/values-zh-rTW/strings.xml",
        )
        val emitted = HashMap<String, String>()
        for (p in files) {
            val text = File(p).readText()
            val m = Regex("""<string name="about_data_bullet_rate_limit">(.*?)</string>""").find(text)
            assertTrue("缺少 about_data_bullet_rate_limit: $p", m != null)
            val value = m!!.groupValues[1]
            assertTrue("限流提示必须含 30: $p", value.contains("30"))
            emitted[p] = value
        }
        // 同语言三份（shared/app）必须逐字一致
        assertTrue(emitted.getValue(files[0]) == emitted.getValue(files[3]))
        assertTrue(emitted.getValue(files[1]) == emitted.getValue(files[4]))
        assertTrue(emitted.getValue(files[2]) == emitted.getValue(files[5]))
    }
}