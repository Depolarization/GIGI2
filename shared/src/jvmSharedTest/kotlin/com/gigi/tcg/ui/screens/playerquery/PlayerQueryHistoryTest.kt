// 最近查询历史仓库单测（2026-12-19 用户整改）：
// - 首次查询写入完整快照（昵称/头像/段位/天梯/巅峰）；
// - 部分回写（昵称空、头像缺、分数 0）不得冲掉已落库的完整字段；
// - 已有记录原位保留，不因再次查看而置顶/重排；新 UID 才插到首位；
// - 旧数据缺字段 / 坏 JSON / 空值兜底不崩。

package com.gigi.tcg.ui.screens.playerquery

import com.gigi.tcg.di.UiPrefsPort
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerQueryHistoryTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    /** 内存版偏好端口：仅单测用，行为与 Android SharedPreferences 键值一致 */
    private class FakePrefs : UiPrefsPort {
        val store = mutableMapOf<String, String>()
        override fun get(key: String): String? = store[key]
        override fun put(key: String, value: String) {
            store[key] = value
        }
    }

    private fun history(prefs: FakePrefs = FakePrefs()) = PlayerQueryHistory(prefs, json)

    @Test
    fun `fresh query writes complete snapshot`() {
        val history = history()
        history.record(
            uid = "146178207",
            nickname = "行云不与",
            avatarUrl = "https://x/avatar.png",
            ladderScore = 2959,
            peakScore = 1125,
        )

        val item = history.items.value.single()
        assertEquals("146178207", item.uid)
        assertEquals("行云不与", item.nickname)
        assertEquals("https://x/avatar.png", item.avatarUrl)
        assertEquals(2959, item.ladderScore)
        assertEquals(1125, item.peakScore)
        // 2959 ∈ [2900, 3000) ⇒ 赤金 5 星
        assertEquals("赤金", item.tier)
        assertEquals(5, item.tierStars)
        assertTrue(item.queriedAt > 0)
    }

    @Test
    fun `partial rewrite keeps prior nickname avatar and scores`() {
        val history = history()
        history.record(
            uid = "146178207",
            nickname = "行云不与",
            avatarUrl = "https://x/avatar.png",
            ladderScore = 2959,
            peakScore = 1125,
        )
        // 第二次进入详情：昵称/头像仍缺、分数未解析（屏蔽态或先到 B 源）
        history.record(
            uid = "146178207",
            nickname = null,
            avatarUrl = null,
            ladderScore = 0,
            peakScore = 0,
        )

        val item = history.items.value.single()
        assertEquals("行云不与", item.nickname)
        assertEquals("https://x/avatar.png", item.avatarUrl)
        assertEquals(2959, item.ladderScore)
        assertEquals(1125, item.peakScore)
        assertEquals("赤金", item.tier)
        assertEquals(5, item.tierStars)
    }

    @Test
    fun `existing record keeps original position and is not reordered`() {
        val history = history()
        history.record(uid = "111111111", nickname = "甲", avatarUrl = null, ladderScore = 2000, peakScore = 800)
        history.record(uid = "222222222", nickname = "乙", avatarUrl = null, ladderScore = 1800, peakScore = 600)
        // 再次查看甲：不应把甲移到首位（第二次记录后顺序已是 [乙, 甲]，原位保留）
        history.record(uid = "111111111", nickname = "甲", avatarUrl = null, ladderScore = 2000, peakScore = 800)

        assertEquals(listOf("222222222", "111111111"), history.items.value.map { it.uid })
    }

    @Test
    fun `new uid inserts at head`() {
        val history = history()
        history.record(uid = "111111111", nickname = "甲", avatarUrl = null, ladderScore = 2000, peakScore = 800)
        history.record(uid = "222222222", nickname = "乙", avatarUrl = null, ladderScore = 1800, peakScore = 600)

        history.record(uid = "333333333", nickname = "丙", avatarUrl = null, ladderScore = 2200, peakScore = 900)

        assertEquals(listOf("333333333", "222222222", "111111111"), history.items.value.map { it.uid })
    }

    @Test
    fun `legacy record missing fields decodes with defaults without throwing`() {
        val prefs = FakePrefs()
        prefs.put(
            PlayerQueryHistory.KEY,
            """[{"uid":"146178207","nickname":"行云不与"}]""",
        )

        val history = history(prefs)
        assertEquals(1, history.items.value.size)
        val item = history.items.value.single()
        assertEquals("146178207", item.uid)
        assertEquals("行云不与", item.nickname)
        assertNull(item.avatarUrl)
        assertEquals(0, item.ladderScore)
        assertEquals(0, item.peakScore)
        assertEquals("", item.tier)
        assertEquals(0, item.tierStars)
    }

    @Test
    fun `blank and malformed history fall back to empty`() {
        val blankPrefs = FakePrefs()
        blankPrefs.put(PlayerQueryHistory.KEY, "   ")
        assertTrue(history(blankPrefs).items.value.isEmpty())

        val badPrefs = FakePrefs()
        badPrefs.put(PlayerQueryHistory.KEY, "{not a json")
        assertTrue(history(badPrefs).items.value.isEmpty())
    }
}
