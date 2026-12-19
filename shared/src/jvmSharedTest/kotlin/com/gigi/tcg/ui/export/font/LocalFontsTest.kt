// 本地字体纯函数单测：显示名校验（空 / 空白 / 1 字 / 6 码点 / 7 码点 / emoji 代理对 / 中文）、
// 映射序列化往返 / 坏 JSON 兜底 / 同名判定、文件头扩展名判定、本地字体 prefs 值往返。
// 不碰私有目录 / IO / 网络。

package com.gigi.tcg.ui.export.font

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalFontsTest {

    @Test
    fun `名称校验 空与全空白不通过`() {
        assertEquals(LocalFontNameError.Empty, validateLocalFontName("", emptyList()))
        assertEquals(LocalFontNameError.Empty, validateLocalFontName("   ", emptyList()))
        assertEquals(LocalFontNameError.Empty, validateLocalFontName("\t\n", emptyList()))
    }

    @Test
    fun `名称校验 1 字与 6 码点通过 7 码点不通过`() {
        assertNull(validateLocalFontName("A", emptyList()))
        assertNull(validateLocalFontName("一二三四五六", emptyList()))
        assertEquals(LocalFontNameError.TooLong, validateLocalFontName("一二三四五六七", emptyList()))
        assertEquals(LocalFontNameError.TooLong, validateLocalFontName("ABCDEFG", emptyList()))
    }

    @Test
    fun `emoji 与代理对按一个码点计数`() {
        // 😀 U+1F600 代理对；5 个 emoji = 5 码点通过
        assertNull(validateLocalFontName("😀😀😀😀😀", emptyList()))
        // 7 个 emoji = 7 码点不通过
        assertEquals(LocalFontNameError.TooLong, validateLocalFontName("😀😀😀😀😀😀😀", emptyList()))
        assertEquals(6, MAX_LOCAL_FONT_NAME_CODE_POINTS)
    }

    @Test
    fun `同名拒绝 不同名通过 去空白后比较`() {
        val existing = listOf("宋体")
        assertEquals(LocalFontNameError.Duplicate, validateLocalFontName("宋体", existing))
        assertEquals(LocalFontNameError.Duplicate, validateLocalFontName(" 宋体 ", existing))
        assertNull(validateLocalFontName("仿宋", existing))
    }

    @Test
    fun `映射序列化往返 坏 JSON 与空值兜底空表`() {
        val records = listOf(
            LocalFontRecord(id = "1-a", name = "宋体", file = "1-a.ttf"),
            LocalFontRecord(id = "2-b", name = "仿宋", file = "2-b.otf"),
        )
        val raw = encodeLocalFonts(records)
        assertEquals(records, decodeLocalFonts(raw))
        assertEquals(emptyList<LocalFontRecord>(), decodeLocalFonts(null))
        assertEquals(emptyList<LocalFontRecord>(), decodeLocalFonts(""))
        assertEquals(emptyList<LocalFontRecord>(), decodeLocalFonts("{not json"))
    }

    @Test
    fun `文件头扩展名判定 OTTO ttc true 0001 0000 识别不出回落 ttf`() {
        assertEquals("otf", fontExtensionFromHeader("OTTO".toByteArray()))
        assertEquals("ttc", fontExtensionFromHeader("ttcf".toByteArray()))
        assertEquals("ttf", fontExtensionFromHeader("true".toByteArray()))
        val ttf = byteArrayOf(0x00, 0x01, 0x00, 0x00)
        assertEquals("ttf", fontExtensionFromHeader(ttf))
        assertEquals("ttf", fontExtensionFromHeader(ByteArray(2)))
    }

    @Test
    fun `本地字体 prefs 值往返 local 前缀 非法回落系统`() {
        val choice = FontChoice.Local("abc-123")
        assertEquals("local:abc-123", choice.prefValue())
        assertEquals(choice, FontChoice.fromPrefs("local:abc-123"))
        assertEquals(FontChoice.System, FontChoice.fromPrefs("local:"))
        assertEquals(FontChoice.System, FontChoice.fromPrefs(null))
        assertEquals(FontChoice.System, FontChoice.fromPrefs("unknown-font"))
    }
}
