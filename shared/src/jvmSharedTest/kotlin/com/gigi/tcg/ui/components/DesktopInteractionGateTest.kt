// P2-6 桌面交互的闸门测试：右键菜单契约 + 「四处网格 / 四个刷新入口 / 四个 Pager / 五个页面限宽」的源码接线。
//
// 为什么不点 UI：工程没有 Robolectric，Compose 桌面真窗本轮又禁开（用户在用主屏）。
// 所以口径照抄工程既有的 SourceGate 惯例：**在剥掉注释的源码上断言符号存在/不存在**，
// 这样「改坏了必红、还原必绿」，同时不依赖任何渲染环境。
package com.gigi.tcg.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopInteractionGateTest {

    private val screens = "src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens"

    /** 去注释：注释里提到某符号不算接线（既有 SourceGate 同一口径） */
    private fun code(relativePath: String): String {
        val file = File(relativePath)
        assertTrue("找不到源码文件：${file.absolutePath}", file.isFile)
        return file.readText()
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    // ---------- 右键菜单契约（纯数据类，可直接单测） ----------

    @Test
    fun `菜单项默认可用且回调原样保存`() {
        var hits = 0
        val item = ContextMenuItem(label = "查看详情", onClick = { hits++ })
        assertTrue("默认应可用", item.enabled)
        assertEquals("查看详情", item.label)
        item.onClick()
        assertEquals("回调必须原样保存（不得包一层新业务）", 1, hits)
    }

    @Test
    fun `禁用项仍保留回调，由平台层决定是否触发`() {
        var hits = 0
        val item = ContextMenuItem(label = "加入牌组", enabled = false, onClick = { hits++ })
        assertFalse(item.enabled)
        // 契约：enabled 只是「显示但不响应」的标记，数据类本身不吞回调（桌面 actual 里判 enabled）
        item.onClick()
        assertEquals(1, hits)
    }

    // ---------- expect / actual 的边界 ----------

    @Test
    fun `commonMain 只声明 expect，桌面专有 API 不得进 common`() {
        val common = code("src/commonMain/kotlin/com/gigi/tcg/ui/components/DesktopContextMenuArea.kt")
        assertTrue("common 必须有 expect 声明", common.contains("expect fun DesktopContextMenuArea"))
        assertFalse("commonMain 不得出现 desktop 专有 ContextMenuArea", common.contains("androidx.compose.foundation.ContextMenuArea"))
    }

    @Test
    fun `Android actual 直接放行且不插手势`() {
        val android = code("src/androidMain/kotlin/com/gigi/tcg/ui/components/DesktopContextMenuArea.android.kt")
        assertTrue("Android actual 必须渲染 content()", android.contains("content()"))
        assertFalse(
            "Android 不得引用 desktop 专有的 androidx.compose.foundation.ContextMenuArea",
            android.contains("androidx.compose.foundation.ContextMenuArea"),
        )
        assertFalse("Android 不得插长按/组合点击", android.contains("combinedClickable") || android.contains("onLongClick"))
    }

    @Test
    fun `桌面 actual 用主题化 DropdownMenu 且尊重 enabled`() {
        val desktop = code("src/desktopMain/kotlin/com/gigi/tcg/ui/components/DesktopContextMenuArea.desktop.kt")
        assertTrue("桌面 actual 必须用 Material DropdownMenu（不能退回浅色 ContextMenuArea）", desktop.contains("DropdownMenu("))
        assertTrue("右键通过 pointerInput 捕获", desktop.contains("onPointerEvent(PointerEventType.Press)"))
        assertTrue("菜单必须以指针为零尺寸锚点（否则会再叠一次父高度）", desktop.contains(".size(0.dp)") && desktop.contains(".offset("))
        assertTrue("禁用项不得触发回调", desktop.contains("if (item.enabled) item.onClick()"))
        assertTrue("空菜单不挂右键拦截（否则右键被吞）", desktop.contains("if (items.isEmpty())"))
    }

    // ---------- 四处网格：固定列数必须换成自适应 ----------

    @Test
    fun `四处网格都按自适应列数建表`() {
        val wiki = code("$screens/cardwiki/CardWikiRoute.kt")
        assertTrue("图鉴网格必须自适应", wiki.contains("cardColumns(") && wiki.contains("GridCells.Fixed(columns)"))
        assertFalse("图鉴不得残留写死 3 列", wiki.contains("GridCells.Fixed(3)"))

        val cardBacks = code("$screens/my/MyCardBacksPage.kt")
        assertTrue("卡背网格必须走 S4 上限算法", cardBacks.contains("cardColumns(") && cardBacks.contains("GridCells.Fixed(columns)"))
        assertTrue("卡背必须夹到 160dp 上限", cardBacks.contains("maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP"))
        assertTrue("卡背必须用缩容器落地上限", cardBacks.contains("widthIn(max = gridMaxDp.dp)"))
        assertTrue("卡背上限 16 列", cardBacks.contains("CARDBACK_MAX_COLUMNS = 16"))
        assertFalse("卡背不得残留写死 3 列", cardBacks.contains("GridCells.Fixed(3)"))

        val pool = code("$screens/deckbuilder/DeckPool.kt")
        assertEquals("角色池与行动池各一处自适应", 2, Regex("""GridCells\.Fixed\(columns\)""").findAll(pool).count())
        assertTrue("角色池最小格宽常量必须在", pool.contains("ROLE_POOL_MIN_ITEM_WIDTH_DP"))
        assertTrue("行动池最小格宽常量必须在", pool.contains("ACTION_POOL_MIN_ITEM_WIDTH_DP"))
        assertTrue("卡池上限 16 列（全屏只增列不放大）", pool.contains("POOL_MAX_COLUMNS = 16"))
        // 2026-12-16 用户图1：卡池不许再用图鉴的 160dp 上限（全屏会把卡面放大 2.2 倍发糊）
        assertTrue("角色池必须用卡池专属上限", pool.contains("ROLE_POOL_MAX_ITEM_WIDTH_DP"))
        assertTrue("行动池必须用卡池专属上限", pool.contains("ACTION_POOL_MAX_ITEM_WIDTH_DP"))
        assertFalse(
            "卡池的两个网格不得再夹 DESKTOP_CARD_MAX_WIDTH_DP",
            pool.contains("maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP"),
        )
    }

    // ---------- 四个刷新入口 ----------

    @Test
    fun `三个路由有刷新入口且我的页不再放刷新按钮`() {
        val home = code("$screens/home/HomeRoute.kt")
        assertTrue("首页刷新图标走 RefreshAction（桌面刷新中转圈）", home.contains("RefreshAction("))

        listOf("rank/RankRoute.kt", "cardstats/CardStatsRoute.kt").forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 必须有桌面刷新入口", text.contains("DesktopRefreshAction("))
        }

        val my = code("$screens/my/MyRoute.kt")
        assertFalse("我的页已移除桌面刷新按钮", my.contains("DesktopRefreshAction("))
        // 2026-12-16 用户图4：我的页连下拉刷新也不许有（桌面滚轮误触会吐转圈），本页无任何刷新入口
        assertFalse("我的页不得再包 PullToRefreshBox", my.contains("PullToRefreshBox("))
        assertFalse("我的页不得再引用 refreshAll", my.contains("refreshAll"))
    }

    /**
     * 2026-12-16 第五轮：桌面端「鼠标滚轮到顶继续滚」会被当成下拉 ⇒ 列表顶部凭空一个刷新圈
     * （排行榜天梯积分/赛事积分两 tab 共用同一处，卡牌统计、首页同病）。分流统一收在
     * `PullToRefreshHost`：桌面退化成普通容器，安卓才包下拉刷新框。三处路由不得再直接写。
     */
    @Test
    fun desktop_lists_have_no_pull_to_refresh_gesture() {
        val host = code("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/components/PullToRefreshHost.kt")
        assertTrue("分流必须按平台分支", host.contains("LocalPlatform.current.isDesktop"))
        assertTrue("安卓分支必须仍包下拉刷新框", host.contains("PullToRefreshBox("))
        listOf(
            "$screens/home/HomeRoute.kt",
            "$screens/rank/RankRoute.kt",
            "$screens/cardstats/CardStatsRoute.kt",
        ).forEach { path ->
            val src = code(path)
            assertTrue("$path 必须走 PullToRefreshHost", src.contains("PullToRefreshHost("))
            assertFalse("$path 不得再直接包 PullToRefreshBox", src.contains("PullToRefreshBox("))
        }
    }

    // ---------- 桌面导航过渡 ----------

    @Test
    fun `桌面 NavHost 关闭交叉淡入避免旧页残影`() {
        val nav = code("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue("桌面必须用 EnterTransition.None", nav.contains("if (desktop) EnterTransition.None"))
        assertTrue("桌面必须用 ExitTransition.None", nav.contains("if (desktop) ExitTransition.None"))
        assertTrue("桌面判定来自 LocalPlatform", nav.contains("val desktop = LocalPlatform.current.isDesktop"))
        assertTrue("每个目的地必须有不透明底板", nav.contains("private fun OpaqueScreen("))
        assertTrue("目的地必须实际包上 OpaqueScreen", nav.contains("OpaqueScreen {"))
    }

    @Test
    fun `组牌器页面根有不透明底色避免切页透出旧页`() {
        val deck = code("$screens/deckbuilder/DeckBuilderRoute.kt")
        assertTrue(
            "组牌器桌面/手机根都必须铺 background，否则 NavHost 切换瞬间会透出旧页",
            deck.contains("background(MaterialTheme.colorScheme.background)"),
        )
    }

    @Test
    fun `桌面卡面与卡背有独立 hover 描边`() {
        val cardFace = code("$screens/deckbuilder/DeckBuilderTiles.kt")
        val cardBack = code("$screens/my/MyCardBacksPage.kt")
        for ((name, src) in listOf("卡面" to cardFace, "卡背" to cardBack)) {
            assertTrue("$name 必须收集 hover 状态", src.contains("collectIsHoveredAsState()"))
            assertTrue("$name 必须挂 hoverable", src.contains(".hoverable(hoverSource"))
            assertTrue("$name 必须有 hover 描边", src.contains("MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)"))
        }
    }

    // ---------- 四个 Pager 的左右箭头 ----------
    @Test
    fun `四个 Pager 都接了左右箭头`() {
        listOf(
            "rank/RankRoute.kt",
            "cardwiki/CardWikiRoute.kt",
            "cardstats/CardStatsRoute.kt",
            "carddetail/CardDetailScreen.kt",
        ).forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 必须接 PagerArrows", text.contains("PagerArrows(pagerState = pagerState"))
        }
        val arrows = code("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/components/DesktopAdaptive.kt")
        assertTrue("箭头在非桌面直接返回（不占位）", arrows.contains("if (!LocalPlatform.current.isDesktop) return"))
        assertTrue("翻页用 animateScrollToPage", arrows.contains("animateScrollToPage"))
    }

    // ---------- 宽窗内容宽 ----------

    @Test
    fun `五个 tab 根页面与二级页都套了内容限宽`() {
        listOf(
            "home/HomeRoute.kt",
            "rank/RankRoute.kt",
            "cardwiki/CardWikiRoute.kt",
            "cardstats/CardStatsRoute.kt",
            "my/MyRoute.kt",
        ).forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 必须套 DesktopContentFrame", text.contains("DesktopContentFrame("))
        }
        val subpages = code("$screens/my/MySubpages.kt")
        assertTrue("四张二级页共用容器必须限宽", subpages.contains("DesktopContentFrame("))
    }

    // ---------- 右键覆盖：5 处真实长按站点 ----------

    @Test
    fun `五处长按站点都有桌面右键入口`() {
        // 首页对局卡 / 排行榜行：整卡包一层 DesktopContextMenuArea
        listOf("home/HomeRoute.kt", "rank/RankRoute.kt").forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 必须包 DesktopContextMenuArea", text.contains("DesktopContextMenuArea(items = menu)"))
        }
        // 卡池两处（角色/行动）与抽屉两处：都通过 DeckCardFace 的 contextMenu 参数下发
        val pool = code("$screens/deckbuilder/DeckPool.kt")
        assertEquals("卡池两处都要传 contextMenu", 2, Regex("""contextMenu = menu""").findAll(pool).count())
        val drawer = code("$screens/deckbuilder/DeckDrawer.kt")
        assertEquals("抽屉角色槽 + 行动格各一处", 2, Regex("""contextMenu = menu""").findAll(drawer).count())
        // 卡背图鉴
        val cardBacks = code("$screens/my/MyCardBacksPage.kt")
        assertTrue("卡背必须有右键「查看」", cardBacks.contains("DesktopContextMenuArea(items = menuItems)"))
        // 卡面小件是唯一挂载点，动作必须来自参数（不复制业务）
        val tiles = code("$screens/deckbuilder/DeckBuilderTiles.kt")
        assertTrue("DeckCardFace 必须暴露 contextMenu 参数", tiles.contains("contextMenu: List<ContextMenuItem> = emptyList()"))
        assertTrue("DeckCardFace 内挂 DesktopContextMenuArea", tiles.contains("DesktopContextMenuArea(items = contextMenu)"))
    }

    @Test
    fun `右键动作复用既有回调而非另写业务`() {
        // 卡池：菜单里的「加入牌组」就是原点击回调 onCycleRole / onCycleAction
        val pool = code("$screens/deckbuilder/DeckPool.kt")
        assertTrue(pool.contains("onClick = { onCycleRole(card.id) }"))
        assertTrue(pool.contains("onClick = { onCycleAction(card) }"))
        // 抽屉：移出角色 / 减一张 / 清空这一叠 = 原 onClick / 角标点击回调
        val drawer = code("$screens/deckbuilder/DeckDrawer.kt")
        assertTrue(drawer.contains("onClick = { onRemoveRole(id) }"))
        assertTrue(drawer.contains("onClick = { onRemoveOne?.invoke(id) }"))
        assertTrue(drawer.contains("onClick = { onRemoveAll(id) }"))
        // 首页与排行榜：复制 UID = 原长按动作（同一份 copyToClipboard + toast）
        listOf("home/HomeRoute.kt", "rank/RankRoute.kt").forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 右键必须复制 UID", text.contains("platform.copyToClipboard("))
        }
    }

    @Test
    fun `卡池两个网格的右键菜单语义正确`() {
        val pool = code("$screens/deckbuilder/DeckPool.kt")
        // ① 角色池：文案随 selected 切换（选中 = 移出角色），动作仍是切换回调
        assertTrue(
            "角色池菜单文案必须按 selected 切换（选中=移出，否则=加入）",
            pool.contains("label = if (selected) removeRoleLabel else addLabel"),
        )
        assertTrue("角色池仍导 deck_context_remove_role 文案", pool.contains("Res.string.deck_context_remove_role"))
        // ② 行动牌池：加/减两条都在，且「加一张」不得在 count 已满时可用（cycle 会清零）
        assertTrue("行动牌池必须有「加一张」", pool.contains("label = addOneLabel"))
        assertTrue("行动牌池必须有「减一张」", pool.contains("label = removeOneLabel"))
        assertTrue("行动牌池仍导 deck_context_remove_one 文案", pool.contains("Res.string.deck_context_remove_one"))
        assertTrue(
            "「加一张」必须以 count < maxCount 且未满编为前提",
            pool.contains("count < card.maxCount && !actionsFull"),
        )
        assertTrue("「减一张」必须走独立回调，不借循环", pool.contains("onClick = { onRemoveOneAction(card.id) }"))
        assertTrue("「减一张」以 count > 0 为前提", pool.contains("val canRemoveOne = !readOnly && !busy && !resolving && count > 0"))
        // ③ 接线：VM 入口一路传到网格
        assertTrue("DeckPool 必须收到 onRemoveOneAction", pool.contains("onRemoveOneAction: (Int) -> Unit,"))
        val route = code("$screens/deckbuilder/DeckBuilderRoute.kt")
        assertTrue(
            "Route 必须把 removeOneActionCard 接进卡池",
            route.contains("onRemoveOneAction = viewModel::removeOneActionCard"),
        )
    }

    @Test
    fun `Android 侧长按手势原样保留`() {
        listOf("home/HomeRoute.kt", "rank/RankRoute.kt").forEach { path ->
            val text = code("$screens/$path")
            assertTrue("$path 的 combinedClickable/onLongClick 不得被右键菜单替代", text.contains("onLongClick = {"))
        }
        val tiles = code("$screens/deckbuilder/DeckBuilderTiles.kt")
        assertTrue("卡面仍走 combinedClickable 双手势位", tiles.contains(".combinedClickable("))
    }
}
