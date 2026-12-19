// 排行榜「从玩家信息页返回不丢滚动位置」防回归：纯函数判定 + 源码闸门。
// 背景：旧 `LaunchedEffect(query) { listState.requestScrollToItem(0) }` 在每次重入组合时
// 无条件回顶，且 listState 是普通 remember，子页返回后 composition 重建即丢位置。

package com.gigi.tcg.ui.screens.rank

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankScrollRestoreTest {

    // ---- 纯函数：query 变化判定（未变不 scroll / 变了才回顶） ----

    @Test
    fun `unchanged query does not request scroll to top`() {
        assertFalse(queryChangedForScroll("", ""))
        assertFalse(queryChangedForScroll("abc", "abc"))
        assertFalse(queryChangedForScroll("  gigi  ", "  gigi  "))
    }

    @Test
    fun `changed query requests scroll to top`() {
        assertTrue(queryChangedForScroll("", "abc"))
        assertTrue(queryChangedForScroll("abc", "abd"))
    }

    // ---- 源码闸门：列表状态持久化 + 旧无条件回顶写法已移除 ----

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/rank/RankRoute.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    @Test
    fun `listState persisted via rememberSaveable and LazyListState Saver`() {
        assertTrue("列表状态必须 rememberSaveable", src.contains("rememberSaveable"))
        assertTrue("列表状态必须带 LazyListState.Saver", src.contains("LazyListState.Saver"))
        assertFalse("不得再用普通 rememberLazyListState 持有列表状态", src.contains("rememberLazyListState"))
    }

    @Test
    fun `unconditional scroll-to-top LaunchedEffect removed`() {
        assertFalse(
            "旧无条件回顶写法必须移除",
            src.contains("LaunchedEffect(query) { listState.requestScrollToItem(0) }"),
        )
        assertTrue("必须记录上一次 query 做变化判定", src.contains("lastQuery"))
        assertTrue("回顶必须包在 query 变化判断内", src.contains("queryChangedForScroll(lastQuery, query)"))
        assertTrue("回顶调用走 requestScrollToItem(0)", src.contains("requestScrollToItem(0)"))
    }

    @Test
    fun `visibleCount 与 query 分页搜索状态随 VM 存活，不从组合状态重建`() {
        assertTrue("visibleCount 必须来自 viewModel", src.contains("viewModel.visibleCount"))
        assertTrue("query 必须来自 viewModel", src.contains("viewModel.query"))
        assertTrue("loadMore 分页入口保留", src.contains("viewModel::loadMore"))
    }
}
