// 天梯双榜搜索的纯函数闸门（§4.3 九条通道 + 保持原顺序）。
// 不碰 Compose / Android，直接调 domain/search 的过滤件；pinyin4j 随 jvmSharedMain 进测试类path。

package com.gigi.tcg.ui.screens.rank

import com.gigi.tcg.data.model.RankInfo
import com.gigi.tcg.domain.search.filterRankList
import com.gigi.tcg.domain.search.matchesNickname
import com.gigi.tcg.domain.search.matchesRankEntry
import com.gigi.tcg.domain.search.matchesUid
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankSearchFilterTest {

    private fun entry(uid: String?, nickname: String?): RankInfo =
        RankInfo(nickname = nickname, uid = uid?.let { JsonPrimitive(it) })

    // ---- #1 UID 精确 ----

    @Test
    fun `uid exact match after normalization`() {
        assertTrue(matchesUid(JsonPrimitive("10001"), "10001"))
        assertFalse(matchesUid(JsonPrimitive("10001"), "10002"))
        assertFalse("uid 为空不命中", matchesUid(null, "10001"))
    }

    // ---- #2 UID 前缀（不做中段 contains） ----

    @Test
    fun `uid prefix match but not mid substring`() {
        assertTrue(matchesUid(JsonPrimitive("10001"), "1000"))
        assertFalse("中段数字不得命中", matchesUid(JsonPrimitive("10001"), "0001"))
    }

    // ---- #3 昵称子串（ignoreCase） ----

    @Test
    fun `nickname substring ignores case and null nickname misses`() {
        assertTrue(matchesNickname("提瓦特旅行者", "旅行"))
        assertTrue(matchesNickname("Traveler", "travel"))
        assertFalse("null 昵称不命中", matchesNickname(null, "旅行"))
    }

    // ---- #4 拼音全拼 ----

    @Test
    fun `pinyin full match and full prefix`() {
        assertTrue(matchesNickname("甘雨", "ganyu"))
        assertTrue(matchesNickname("甘雨", "gan"))
    }

    // ---- #5 首字母前缀（单字母不得借第二字命中） ----

    @Test
    fun `pinyin initials prefix does not borrow second character`() {
        assertTrue(matchesNickname("甘雨", "gy"))
        assertFalse("单字母 y 不能借第二字「雨」命中", matchesNickname("甘雨", "y"))
    }

    // ---- #6 多音字任一读音 ----

    @Test
    fun `polyphone matches any reading`() {
        assertTrue(matchesNickname("交给我吧", "jgw"))
        assertTrue(matchesNickname("交给我吧", "jiaogei"))
    }

    // ---- #7 非中文：拉丁子串 / 假名 emoji 原字符子串 ----

    @Test
    fun `non chinese raw substring matches`() {
        assertTrue(matchesNickname("たびびと", "たび"))
        assertTrue(matchesNickname("玩家😀", "😀"))
        assertFalse("无关假名不命中", matchesNickname("たびびと", "あ"))
    }

    // ---- #8 大小写 / 空格归一 ----

    @Test
    fun `query case and spaces are normalized`() {
        assertTrue(matchesNickname("甘雨", " GY "))
        assertTrue(matchesNickname("甘雨", "GaNyU"))
        assertTrue(matchesUid(JsonPrimitive("10001"), " 10001 "))
    }

    // ---- #9 空 query 全部命中 ----

    @Test
    fun `blank query matches everything`() {
        assertTrue(matchesRankEntry(entry("10001", "甘雨"), ""))
        assertTrue(matchesRankEntry(entry(null, null), "   "))
    }

    // ---- 综合：榜行 UID 或昵称任一通道命中；过滤保持原顺序 ----

    @Test
    fun `entry matches via uid or nickname and filter keeps order`() {
        val items = listOf(
            entry("10001", "甘雨"),
            entry("10002", "凯亚"),
            entry("20001", "迪奥娜"),
        )
        // UID 前缀命中前两条，顺序保持原列表相对次序
        assertEquals(listOf("10001", "10002"), filterRankList(items, "100").map { it.info.uid?.contentOrNull })
        // 昵称拼音命中凯亚
        assertEquals(listOf("10002"), filterRankList(items, "kaiya").map { it.info.uid?.contentOrNull })
        // 空 query 原样返回，名次逐一对齐原榜，顺序不变
        assertEquals(items.map { it.uid?.contentOrNull }, filterRankList(items, "").map { it.info.uid?.contentOrNull })
        assertEquals(items.map { it.uid?.contentOrNull }, filterRankList(items, "   ").map { it.info.uid?.contentOrNull })
        // 无命中返回空表
        assertTrue(filterRankList(items, "zzzz").isEmpty())
    }

    // ---- 真实名次：过滤后行保留原榜名次，不用过滤后序号重排 ----

    @Test
    fun `filtered row keeps original list rank not filtered index`() {
        // 第 7 名（下标 6）被搜索命中；过滤后只剩它，行上屏名次仍为 7，不重排为 1
        val items = List(7) { idx ->
            entry(uid = "1000${idx + 1}", nickname = if (idx == 6) "七七" else "路人${idx + 1}")
        }
        val hits = filterRankList(items, "qiqi")
        assertEquals(1, hits.size)
        assertEquals(7, hits.first().rank)
        assertEquals("10007", hits.first().info.uid?.contentOrNull)
        // 空 query 名次逐一对齐原榜 1..7
        assertEquals((1..7).toList(), filterRankList(items, "").map { it.rank })
    }
}
