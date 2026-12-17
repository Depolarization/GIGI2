// 导航 v2 的壳层一致性闸门（2026-12-14 自检）：把「看起来只是样式、其实会破坏一致性」的几点钉住。
// 工程无 Compose UI 测试，沿用 sourceText 闸门惯例：只断言结构/符号，不启动窗口。
package com.gigi.tcg.ui.navigation

import com.gigi.tcg.sourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavV2ConsistencyGateTest {

    @Test
    fun `records host uses the app tab style and desktop content frame`() {
        val records = sourceText("src/main/java/com/gigi/tcg/ui/screens/records/RecordsRoute.kt")
        assertTrue("记录宿主必须走宽窗内容列，和首页/排行/统计/图鉴同一 1200dp 口径",
            records.contains("DesktopContentFrame(modifier = modifier)"))
        assertTrue("两个子页页签必须用工程既有的 TabRow（secondary indicator）",
            records.contains("TabRow(selectedTabIndex = tab)"))
        assertFalse("不得退回 PrimaryTabRow（顶层导航的 primary indicator 不属于页内页签）",
            records.contains("PrimaryTabRow("))
        assertTrue("切子页必须保存另一页的可保存状态（旬选中/滚动/抽屉档位）",
            records.contains("rememberSaveableStateHolder"))
        assertTrue("两个子页必须用 SaveableStateProvider 包裹", records.contains("SaveableStateProvider(tab)"))
    }

    @Test
    fun `no global deck fab and query opens its own page`() {
        // 2026-12-15 二轮：组牌器 / UID 查询都不能是「一个顶栏一个 FAB」的常驻按钮。
        // 现状 = 两个入口都收进「我的 → 更多功能」，壳层顶栏只剩账户图标。
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertFalse("壳层不得再有全局组牌 FAB", nav.contains("FloatingActionButton"))
        assertFalse("FAB 取消后不得残留内容避让常量", nav.contains("FAB_CONTENT_CLEARANCE"))
        assertFalse("UID 查询不得再走对话框开关", nav.contains("queryOpen"))
        assertFalse("顶栏不得常驻玩家查询图标", nav.contains("PersonSearch"))
        assertTrue("UID 查询必须有独立路由", nav.contains("ROUTE_PLAYER_QUERY = \"playerquery\""))
        assertTrue("路由必须挂上查询页", nav.contains("PlayerQueryRoute("))
        assertTrue("账户页必须在换账号重建后原路恢复", nav.contains("ShellMemory"))
        assertTrue("恢复标记必须是一次性消费", nav.contains("consumeProfileRestore"))
        assertTrue("账户页必须回调打开玩家查询页", nav.contains("onOpenPlayerQuery ="))

        val my = sourceText("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt")
        assertTrue("组牌器入口落在「我的」页更多功能卡", my.contains("deckbuilder_entry"))
        assertTrue("玩家查询入口与组牌器同卡", my.contains("query_title"))
        assertTrue("更多功能分区必须存在", my.contains("my_section_more"))
    }

    @Test
    fun `account asset rows keep a consistent leading icon rhythm`() {
        val my = sourceText("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt")
        assertTrue("我的卡组行必须有 leading icon", my.contains("leadingIcon = Icons.Outlined.Style"))
        assertTrue("卡背图鉴行必须有 leading icon", my.contains("leadingIcon = Icons.Outlined.Wallpaper"))
        assertTrue("关于行必须继续有 leading icon", my.contains("leadingIcon = Icons.Outlined.Info"))
        assertTrue("账户页桌面宽必须按设计稿 680dp 收窄",
            my.contains("PROFILE_CONTENT_MAX_WIDTH = 680.dp"))
        assertTrue("收窄值必须传给 DesktopContentFrame",
            my.contains("maxWidth = PROFILE_CONTENT_MAX_WIDTH"))
    }

    @Test
    fun `recent query card mirrors opponent card and offers no delete`() {
        // 2026-12-16 三轮（用户图 1/2）：最近查询卡复刻首页对手材料卡，只去掉胜负列；
        // 记录快照要带段位与天梯/巅峰分；并且**不提供任何删除入口**（长按/hover 按钮/清空都不要）。
        val route = sourceText("src/main/java/com/gigi/tcg/ui/screens/playerquery/PlayerQueryRoute.kt")
        assertTrue("列表必须复用首页卡版式的组件", route.contains("RecentPlayerCard("))
        assertTrue("右侧两行必须取首页同一套前缀文案", route.contains("Res.string.home_ladder_prefix"))
        assertTrue("巅峰无分时用首页占位文案", route.contains("Res.string.home_peak_placeholder"))
        assertTrue("列宽必须按内容取宽后居中（首页 V37-3 口径）", route.contains("width(IntrinsicSize.Max)"))
        // 2026-12-16 四轮（用户图3）：段位不再拼在 UID 行，改到右列「天梯」上方，字号/颜色不变
        assertTrue("段位必须走 tierColor 着色", route.contains("color = tierColor(tierText)"))
        assertFalse("段位不得再拼在 UID 行（\"  ·  \" 拼接已撤）", route.contains("\"  ·  \$tierText\""))
        assertTrue("段位须排在天梯行之前", route.indexOf("text = tierText") < route.indexOf("\"\$ladderPrefix"))
        assertFalse("不得再出现胜负文案", route.contains("home_result_win"))
        assertFalse("不得再挂长按删除", route.contains("onLongClick"))
        assertFalse("不得再挂 hover 删除按钮", route.contains("DeleteOutline"))
        assertFalse("不得再引用删除文案", route.contains("query_delete_record"))

        val history = sourceText("src/main/java/com/gigi/tcg/ui/screens/playerquery/PlayerQueryHistory.kt")
        assertTrue("快照必须落段位名", history.contains("val tier: String"))
        assertTrue("快照必须落段位星数", history.contains("val tierStars: Int"))
        assertTrue("快照必须落天梯分", history.contains("val ladderScore: Int"))
        assertTrue("快照必须落巅峰分", history.contains("val peakScore: Int"))
        assertFalse("仓库侧不得留删除方法", history.contains("fun remove("))
    }

    @Test
    fun `player query hides account action and aligns recent list to the query field`() {
        // 2026-12-16 七轮：① 查询页从「我的」push 进来，右上账号图标与返回箭头同义，该页隐藏；
        // ② 小标题 start 4dp 与列表 horizontal 8dp 都向输入框的 16dp 左缘收拢。
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue(
            "查询页与卡牌详情页顶栏不得显示账号图标",
            nav.contains("if (currentRoute != ROUTE_PLAYER_QUERY && currentRoute != ROUTE_CARD_DETAIL) {"),
        )
        val route = sourceText("src/main/java/com/gigi/tcg/ui/screens/playerquery/PlayerQueryRoute.kt")
        assertTrue("最近查询列表左右 16dp（对齐输入框左缘）",
            route.contains("contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)"))
        assertFalse("小标题不得再多缩 4dp", route.contains("padding(start = 4.dp, top = 16.dp)"))
        assertTrue("小标题只保留顶距", route.contains("modifier = Modifier.padding(top = 16.dp)"))
    }
}
