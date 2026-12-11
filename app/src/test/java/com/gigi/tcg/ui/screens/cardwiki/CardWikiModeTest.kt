package com.gigi.tcg.ui.screens.cardwiki

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardWikiModeTest {

    @Test
    fun `中文自行巧局筛选命中`() {
        assertTrue(isAutoModeSelection(mapOf("特殊模式" to "自行巧局")))
    }

    @Test
    fun `英文 Automatic Artistry 也命中`() {
        assertTrue(isAutoModeSelection(mapOf("Special Mode" to "Automatic Artistry")))
        assertTrue(isAutoModeSelection(mapOf("Special Mode" to " automatic artistry ")))
    }

    @Test
    fun `空筛选与其他筛选不命中`() {
        assertFalse(isAutoModeSelection(emptyMap()))
        assertFalse(isAutoModeSelection(mapOf("特殊模式" to "")))
        assertFalse(isAutoModeSelection(mapOf("元素" to "冰元素")))
    }
}
