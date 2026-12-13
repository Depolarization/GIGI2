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
    fun `phone fab reserves content clearance and profile survives account rebuild`() {
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue("手机 FAB 的 76dp 内容避让必须存在", nav.contains("FAB_CONTENT_CLEARANCE = 76.dp"))
        assertTrue("避让必须真的加在 NavHost 上", nav.contains("padding(bottom = fabContentClearance)"))
        assertTrue("账户页必须在换账号重建后原路恢复", nav.contains("ShellMemory"))
        assertTrue("恢复标记必须是一次性消费", nav.contains("consumeProfileRestore"))
        assertTrue("记录页自带旬列表 dock，不得再叠组牌 FAB",
            nav.contains("val showDeckFab = showNav && tabRoute != ROUTE_RECORDS"))
        assertTrue("FAB 避让只跟随 showDeckFab，不能把记录页整体上抬",
            nav.contains("if (!useRail && showDeckFab)"))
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
}
