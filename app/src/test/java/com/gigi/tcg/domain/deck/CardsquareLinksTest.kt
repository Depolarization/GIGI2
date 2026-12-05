package com.gigi.tcg.domain.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 卡牌广场的链接派生（V57）：缩略图 URL、wiki_url → content id。 */
class CardsquareLinksTest {

    private val icon = "https://static.example.com/card/311101.png"

    @Test
    fun `thumb query is the measured resize spec`() {
        assertEquals("?x-oss-process=image/resize,m_fixed,h_275,w_160", CARD_THUMB_QUERY)
    }

    @Test
    fun `cardThumbUrl returns null for blank input`() {
        assertNull(cardThumbUrl(null))
        assertNull(cardThumbUrl(""))
        assertNull(cardThumbUrl("   "))
    }

    @Test
    fun `cardThumbUrl appends the thumb query to a plain url`() {
        assertEquals("$icon$CARD_THUMB_QUERY", cardThumbUrl(icon))
        assertEquals("$icon$CARD_THUMB_QUERY", cardThumbUrl("  $icon  "))
    }

    @Test
    fun `cardThumbUrl returns a url that already carries a query string unchanged`() {
        val resized = "$icon?x-oss-process=image/resize,h_100"
        assertEquals(resized, cardThumbUrl(resized))
        assertEquals("$icon?a=1&b=2", cardThumbUrl("$icon?a=1&b=2"))
    }

    @Test
    fun `wikiContentId extracts the numeric content id`() {
        assertEquals(5406L, wikiContentId("https://baike.mihoyo.com/ys/obc/content/5406/detail?from=deck"))
    }

    @Test
    fun `wikiContentId returns null when there is no content id`() {
        assertNull(wikiContentId("https://baike.mihoyo.com/ys/obc/item/abc"))
        // 只有数字、没有 /content/{id}/ 结构
        assertNull(wikiContentId("https://example.com/5406"))
        // 缺尾斜杠同样不算
        assertNull(wikiContentId("https://baike.mihoyo.com/ys/obc/content/5406"))
    }

    @Test
    fun `wikiContentId returns null for null or blank input`() {
        assertNull(wikiContentId(null))
        assertNull(wikiContentId(""))
        assertNull(wikiContentId("   "))
    }

    @Test
    fun `wikiContentId returns null when the id does not fit in a Long`() {
        assertNull(wikiContentId("https://baike.mihoyo.com/ys/obc/content/99999999999999999999/detail"))
    }
}
