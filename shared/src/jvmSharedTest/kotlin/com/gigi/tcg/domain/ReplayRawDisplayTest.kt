// 最近对局原样展示闸门（2026-12-19 晚用户裁定：服务端脏数据如实展示，无需清洗）。
// 上一轮的 normalizeGcgMatches（去重 + opposite==self 置空）已撤销，不得回流。

package com.gigi.tcg.domain

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayRawDisplayTest {

    private fun source(path: String): String {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/$path")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        return file.readText()
    }

    private fun code(path: String): String = source(path)
        .replace(Regex("(?s)/\\*.*?\\*/"), " ")
        .replace(Regex("(?m)//[^\n]*"), " ")

    @Test
    fun `最近对局按服务端原始 replays 原样映射 不再归一化`() {
        val profile = code("domain/PlayerProfile.kt")
        assertTrue("replays 必须原样取服务端数据", profile.contains("val list = data.replays.orEmpty()"))
        assertFalse("normalizeGcgMatches 不得回流", profile.contains("normalizeGcgMatches"))
        assertFalse("不得再按 pair 掩码置空 opposite", profile.contains("opposite = maskedOpposite"))
        assertFalse("不得再按复合键去重", profile.contains("matchKey("))
        assertFalse("不得再判 sameSide 掩码", profile.contains("private fun sameSide"))
    }

    @Test
    fun `收藏对局同理如实展示 不做归一化`() {
        val favorites = code("ui/screens/my/MyFavoritesPage.kt")
        assertTrue("收藏对局必须原样取 favouriteMatches", favorites.contains("matchData?.favouriteMatches.orEmpty()"))
        assertFalse("收藏对局不得再调 normalizeGcgMatches", favorites.contains("normalizeGcgMatches"))
    }
}