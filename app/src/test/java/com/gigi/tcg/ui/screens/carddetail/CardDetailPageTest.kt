package com.gigi.tcg.ui.screens.carddetail

import org.junit.Assert.assertEquals
import org.junit.Test

class CardDetailPageTest {

    @Test
    fun `有自巧才是两页`() {
        assertEquals(2, cardDetailPageCount(hasAuto = true))
        assertEquals(1, cardDetailPageCount(hasAuto = false))
    }

    @Test
    fun `图鉴自巧筛选且卡有自巧时首屏为自巧页`() {
        assertEquals(
            CARD_DETAIL_PAGE_AUTO,
            resolveInitialPage(requested = 1, hasAuto = true, remembered = null),
        )
    }

    @Test
    fun `图鉴非自巧强制标准页覆盖记忆`() {
        assertEquals(
            CARD_DETAIL_PAGE_STANDARD,
            resolveInitialPage(requested = 0, hasAuto = true, remembered = 1),
        )
    }

    @Test
    fun `其他入口按本次启动记忆`() {
        assertEquals(
            CARD_DETAIL_PAGE_AUTO,
            resolveInitialPage(requested = -1, hasAuto = true, remembered = 1),
        )
        assertEquals(
            CARD_DETAIL_PAGE_STANDARD,
            resolveInitialPage(requested = -1, hasAuto = true, remembered = null),
        )
        assertEquals(
            CARD_DETAIL_PAGE_STANDARD,
            resolveInitialPage(requested = -1, hasAuto = true, remembered = 0),
        )
    }

    @Test
    fun `无自巧时任何请求都回标准页`() {
        assertEquals(
            CARD_DETAIL_PAGE_STANDARD,
            resolveInitialPage(requested = 1, hasAuto = false, remembered = 1),
        )
        assertEquals(
            CARD_DETAIL_PAGE_STANDARD,
            resolveInitialPage(requested = -1, hasAuto = false, remembered = 1),
        )
    }
}
