// 字体「名字即状态」三元组恒等闸门（报告 §3.9 / §9.3 FontSettingStateTest）。
//
// 8 态下 (prefs 记的 id, 下一次导出实际字体) 必须恒等：
// 下载中 / 失败 / 校验失败 / 离线 / 取消 / 未安装时，实际字体恒为系统；
// 只有「已安装且 prefs 选了 noto」才是思源黑体。纯函数断言，不联网、不碰私有目录。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.data.github.FONT_ID_NOTO_SANS_CJK_SC
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FontSettingStateTest {

    private fun state(
        pref: FontChoice = FontChoice.System,
        installed: Boolean = false,
        status: FontDownloadStatus = FontDownloadStatus.Idle,
    ) = FontSettingState(prefChoice = pref, installed = installed, status = status)

    @Test
    fun `初始未下载 三列恒为系统字体`() {
        val triple = effectiveTriple(state())
        assertEquals("system", triple.prefsId)
        assertEquals(FontChoice.System, triple.actualFont)
    }

    @Test
    fun `下载中 无论 prefs 记什么 实际字体恒为系统`() {
        listOf(0, 42, 100).forEach { percent ->
            val triple = effectiveTriple(
                state(pref = FontChoice.NotoSansCjkSc, status = FontDownloadStatus.Downloading(percent)),
            )
            assertEquals(FONT_ID_NOTO_SANS_CJK_SC, triple.prefsId)
            assertEquals("下载中 $percent% 实际必须回落系统字体", FontChoice.System, triple.actualFont)
        }
    }

    @Test
    fun `下载完成且校验通过 实际字体才是思源黑体`() {
        val triple = effectiveTriple(
            state(pref = FontChoice.NotoSansCjkSc, installed = true, status = FontDownloadStatus.Available),
        )
        assertEquals(FONT_ID_NOTO_SANS_CJK_SC, triple.prefsId)
        assertEquals(FontChoice.NotoSansCjkSc, triple.actualFont)
    }

    @Test
    fun `校验失败 不写 prefs 实际字体回落系统`() {
        // 校验失败路径 prefs 保持 system（VM 只在两文件复核通过后才写）；状态层同样回落系统
        val triple = effectiveTriple(state(pref = FontChoice.System, status = FontDownloadStatus.VerifyFailed))
        assertEquals("system", triple.prefsId)
        assertEquals(FontChoice.System, triple.actualFont)
        // 即便状态里残留 noto 选择，未安装也不得把它当成实际字体
        val fallback = effectiveTriple(state(pref = FontChoice.NotoSansCjkSc, status = FontDownloadStatus.VerifyFailed))
        assertEquals(FontChoice.System, fallback.actualFont)
    }

    @Test
    fun `下载失败 取消 离线 实际字体均为系统`() {
        listOf(
            FontDownloadStatus.Failed,
            FontDownloadStatus.Cancelled,
            FontDownloadStatus.Offline,
        ).forEach { status ->
            val triple = effectiveTriple(state(pref = FontChoice.NotoSansCjkSc, status = status))
            assertEquals(FontChoice.System, triple.actualFont)
        }
    }

    @Test
    fun `杀进程重启 由文件复核 + prefs 重建`() {
        // 已装且 prefs 选 noto → 思源
        val alive = effectiveTriple(
            state(pref = FontChoice.NotoSansCjkSc, installed = true, status = FontDownloadStatus.Available),
        )
        assertEquals(FontChoice.NotoSansCjkSc, alive.actualFont)
        // 文件缺失（在途任务作废 / 被清理）→ 回落系统
        val reinstall = effectiveTriple(
            state(pref = FontChoice.NotoSansCjkSc, installed = false, status = FontDownloadStatus.Idle),
        )
        assertEquals(FontChoice.System, reinstall.actualFont)
    }

    @Test
    fun `枚举与 prefs 值双向映射 未知值回落系统`() {
        assertEquals(FontChoice.System, FontChoice.fromPrefs(null))
        assertEquals(FontChoice.System, FontChoice.fromPrefs(""))
        assertEquals(FontChoice.System, FontChoice.fromPrefs("  "))
        assertEquals(FontChoice.System, FontChoice.fromPrefs("unknown-font"))
        assertEquals(FontChoice.NotoSansCjkSc, FontChoice.fromPrefs(FONT_ID_NOTO_SANS_CJK_SC))
        assertEquals(FontChoice.System, FontChoice.System.prefValue().let { FontChoice.fromPrefs(it) })
        assertEquals(FONT_ID_NOTO_SANS_CJK_SC, FontChoice.NotoSansCjkSc.prefValue())
    }

    @Test
    fun `字体模块不存在缺字预检调用`() {
        val sources = listOf(
            "src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontSettings.kt",
            "src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontStore.kt",
            "src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontSettingsViewModel.kt",
        )
        sources.forEach { path ->
            val file = File(path)
            assertFalse("字体源码缺失：$path", !file.exists())
            val text = file.readText()
            assertFalse("不得出现 hasGlyph 缺字检测：$path", text.contains("hasGlyph"))
            assertFalse("不得出现 unicharToGlyph 缺字检测：$path", text.contains("unicharToGlyph"))
        }
    }

    @Test
    fun `本地字体记录在列表内才生效 缺失回落系统`() {
        val record = LocalFontRecord(id = "x", name = "宋体", file = "x.ttf")
        val alive = FontSettingState(
            prefChoice = FontChoice.Local("x"),
            installed = true,
            status = FontDownloadStatus.Available,
            localFonts = listOf(record),
        )
        assertEquals(FontChoice.Local("x"), alive.effectiveChoice)
        val missing = FontSettingState(
            prefChoice = FontChoice.Local("x"),
            installed = true,
            status = FontDownloadStatus.Available,
            localFonts = emptyList(),
        )
        assertEquals(FontChoice.System, missing.effectiveChoice)
    }

    @Test
    fun `未安装的 noto 选择不参与实际字体`() {
        assertFalse(
            state(pref = FontChoice.NotoSansCjkSc, installed = false).effectiveChoice ==
                FontChoice.NotoSansCjkSc,
        )
    }

    @Test
    fun `体积未知或为零 显示破折号 不出现小数体积`() {
        assertEquals("—", formatFontSizeMiB(0L))
        assertEquals("—", formatFontSizeMiB(-1L))
        assertFalse(formatFontSizeMiB(0L).contains("0.0"))
    }

    @Test
    fun `已知体积 按 MiB 保留一位小数`() {
        assertEquals("1.0", formatFontSizeMiB(1_048_576L))
        assertEquals("10.0", formatFontSizeMiB(10_485_760L))
    }
}
