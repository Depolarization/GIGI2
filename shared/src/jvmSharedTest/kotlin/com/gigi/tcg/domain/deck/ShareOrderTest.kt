package com.gigi.tcg.domain.deck

import org.junit.Assert.assertEquals
import org.junit.Test

/** 分享码内行动牌排序（V57）：官方样本码里的行动牌全部是 id 升序、重复牌相邻。 */
class ShareOrderTest {

    @Test
    fun `sorts shuffled ids in ascending order`() {
        assertEquals(
            listOf(311101, 312001, 333001, 333002),
            sortActionIdsForShare(listOf(333002, 311101, 333001, 312001)),
        )
    }

    @Test
    fun `puts duplicates next to each other`() {
        assertEquals(listOf(5, 5, 5, 7, 7, 9), sortActionIdsForShare(listOf(7, 5, 9, 5, 7, 5)))
    }

    @Test
    fun `returns an empty list for an empty input`() {
        assertEquals(emptyList<Int>(), sortActionIdsForShare(emptyList()))
    }

    @Test
    fun `leaves an already sorted input unchanged`() {
        val sorted = listOf(5, 5, 7, 9)
        assertEquals(sorted, sortActionIdsForShare(sorted))
    }

    @Test
    fun `does not mutate the input`() {
        val input = mutableListOf(9, 5, 7)
        val result = sortActionIdsForShare(input)
        assertEquals(listOf(5, 7, 9), result)
        assertEquals(listOf(9, 5, 7), input)
    }
}
