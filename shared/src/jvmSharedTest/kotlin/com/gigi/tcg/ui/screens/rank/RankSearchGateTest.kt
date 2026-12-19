// 天梯搜索布局闸门（§4.2 / §4.4）：源码文本断言，防后人把搜索框挪进三态分支或改丢 query 参数。
// 范式对照 RankRowMaterialGateTest.kt：工作目录 = shared 模块根，读 jvmSharedMain 真实源码。

package com.gigi.tcg.ui.screens.rank

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankSearchGateTest {

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/rank/RankRoute.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    @Test
    fun `搜索框位于 TabRow 与 HorizontalPager 之间`() {
        val tabRow = src.indexOf("TabRow(")
        val search = src.indexOf("CompactSearchField(")
        val pager = src.indexOf("HorizontalPager(")
        assertTrue("找不到 TabRow(", tabRow >= 0)
        assertTrue("找不到 CompactSearchField(", search >= 0)
        assertTrue("找不到 HorizontalPager(", pager >= 0)
        assertTrue("搜索框必须排在 TabRow 之后", search > tabRow)
        assertTrue("搜索框必须排在 HorizontalPager 之前", search < pager)
    }

    @Test
    fun `RankPageContent 签名含 query 参数`() {
        val start = src.indexOf("private fun RankPageContent(")
        assertTrue("找不到 RankPageContent", start >= 0)
        val end = src.indexOf(") {", start)
        assertTrue("RankPageContent 签名未闭合", end > start)
        val signature = src.substring(start, end)
        assertTrue("RankPageContent 签名必须含 query: String", signature.contains("query: String"))
    }

    @Test
    fun `Loading NotLoaded Error 三态分支内不出现搜索框且 Error 仍走重试`() {
        val whenStart = src.indexOf("when (list) {")
        val contentStart = src.indexOf("is AsyncRankList.Content ->", whenStart)
        assertTrue("找不到 when(list) 或 Content 分支", whenStart >= 0 && contentStart > whenStart)
        val threeStates = src.substring(whenStart, contentStart)
        assertFalse("三态分支内不得出现搜索框", threeStates.contains("CompactSearchField("))
        // Error 态仍走 ErrorState + onRetry，不被搜索空态顶替
        assertTrue("Error 分支必须保留 ErrorState", threeStates.contains("ErrorState("))
        assertTrue("Error 分支必须保留 onRetry", threeStates.contains("onRetry"))
    }

    @Test
    fun `搜索空态复用共享 EmptyState 且不再带已加载玩家口径文案`() {
        val contentStart = src.indexOf("is AsyncRankList.Content ->")
        assertTrue("找不到 Content 分支", contentStart >= 0)
        val content = src.substring(contentStart)
        // 搜索空态与 rank_empty 走同一个共享 EmptyState 组件（图标 / 字号 / 间距排版一致）
        assertTrue("搜索空态必须复用共享 EmptyState", content.contains("EmptyState("))
        assertFalse("不得再引用 rank_search_loaded_only 文案", content.contains("rank_search_loaded_only"))
        assertFalse("不得再保留底部搜索口径注脚", content.contains("rank-search-note"))
    }
}
