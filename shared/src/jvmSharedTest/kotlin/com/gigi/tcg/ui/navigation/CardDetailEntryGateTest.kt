// V68 四条入口链路的回归锁（纯 JVM，工程无 Robolectric）：
// A 统计列表整行可点 → 卡牌详情；B 玩家弹窗角色胶囊可点 → 卡牌详情；
// C 组牌器卡池与卡牌图鉴共用同一套卡面加载动画（shimmer + crossfade）；D 组牌器进详情首次技能页、之后按本次启动最后停留页。
// 源码闸门统一跑在剥掉注释的源码上（注释里提到符号不算数）。
package com.gigi.tcg.ui.navigation

import com.gigi.tcg.data.model.WikiCardEntry
import com.gigi.tcg.data.model.WikiChannelNode
import com.gigi.tcg.data.repo.WikiListData
import com.gigi.tcg.domain.buildWikiCardNameIndex
import com.gigi.tcg.ui.screens.carddetail.CardDetailTabMemory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardDetailEntryGateTest {

    // ---- 纯函数：牌名 → 图鉴 contentId ----

    private fun entry(id: Int?, title: String?) = WikiCardEntry(contentId = id, title = title)

    private fun data(roles: List<WikiCardEntry>, actions: List<WikiCardEntry> = emptyList()) = WikiListData(
        list = listOf(
            WikiChannelNode(
                children = listOf(
                    WikiChannelNode(list = roles),
                    WikiChannelNode(list = actions),
                ),
            ),
        ),
    )

    @Test
    fun `role titles drop the wiki suffix and map to content id`() {
        val index = buildWikiCardNameIndex(
            data(roles = listOf(entry(1102, "凯亚【角色牌】"), entry(2203, "安柏【角色牌】"))),
        )
        assertEquals(1102L, index["凯亚"])
        assertEquals(2203L, index["安柏"])
        assertNull("带后缀的原标题不该留在表里", index["凯亚【角色牌】"])
    }

    @Test
    fun `titles are trimmed and same name keeps the first hit`() {
        val index = buildWikiCardNameIndex(
            data(
                roles = listOf(entry(1, " 凯亚【角色牌】 "), entry(2, "凯亚【角色牌】")),
                actions = listOf(entry(3, "交给我吧！")),
            ),
        )
        assertEquals("同名先到先得", 1L, index["凯亚"])
        assertEquals("行动牌无后缀也应进表", 3L, index["交给我吧！"])
    }

    @Test
    fun `missing id or blank title never enters the index`() {
        val index = buildWikiCardNameIndex(
            data(roles = listOf(entry(null, "无 id"), entry(9, null), entry(10, "【角色牌】"))),
        )
        assertTrue("空表也不许塞进空串键", index.isEmpty())
    }

    @Test
    fun `null data yields an empty index instead of throwing`() {
        assertTrue(buildWikiCardNameIndex(null).isEmpty())
        assertTrue(buildWikiCardNameIndex(WikiListData(list = null)).isEmpty())
    }

    // ---- 进程内 Tab 记忆 ----

    @Test
    fun `tab memory keeps the last settled page for the process`() {
        CardDetailTabMemory.resetForTest()
        assertNull("冷启动没有记忆，组牌器据此回落到标准页", CardDetailTabMemory.lastPage)
        CardDetailTabMemory.remember(1)
        assertEquals(1, CardDetailTabMemory.lastPage)
        CardDetailTabMemory.remember(0)
        assertEquals("后一次停留覆盖前一次", 0, CardDetailTabMemory.lastPage)
    }

    // ---- 源码闸门 ----

    private fun code(path: String): String {
        // P1-4b：cardwiki 页面已迁 :shared ⇒ 两个根都试一次
        val file = listOf(
            File("src/main/java/com/gigi/tcg/$path"),
            File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/$path"),
        ).firstOrNull { it.exists() } ?: File("src/main/java/com/gigi/tcg/$path")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        return file.readText()
            .replace(Regex("(?s)/\\*.*?\\*/"), " ")
            .replace(Regex("(?m)//[^\n]*"), " ")
    }

    /** 截出某个顶层函数/Composable 的正文（到下一个同缩进的 `private fun`/`@Composable` 前） */
    private fun block(src: String, signature: String): String {
        val start = src.indexOf(signature)
        assertTrue("找不到 $signature", start >= 0)
        val rest = src.substring(start + signature.length)
        val next = Regex("\\n(private fun|@Composable|internal fun)").find(rest)
        return if (next == null) rest else rest.substring(0, next.range.first)
    }

    @Test
    fun `stats rows are clickable and headers are not`() {
        val route = code("ui/screens/cardstats/CardStatsRoute.kt")
        val charRow = block(route, "private fun CharCardRow")
        val actionRow = block(route, "private fun ActionCardRow")
        assertTrue("角色行整行可点", charRow.contains(".clickable(onClick = onClick)"))
        assertTrue("行动行整行可点", actionRow.contains(".clickable(onClick = onClick)"))
        assertTrue(
            "水波纹要盖住整行留白：clickable 必须在 padding 之前",
            charRow.indexOf(".clickable(") < charRow.indexOf(".padding(vertical = ListRowVerticalPadding)"),
        )

        val charHeader = block(route, "private fun CharTableHeader")
        val actionHeader = block(route, "private fun ActionTableHeader")
        assertFalse("表头不许可点", charHeader.contains("clickable") || charHeader.contains("onClick"))
        assertFalse("表头不许可点", actionHeader.contains("clickable") || actionHeader.contains("onClick"))

        assertTrue("点击要上抛详情", route.contains("viewModel.requestOpenCard(card.name)"))
        assertTrue("路由层要消费 openCardId", route.contains("onOpenCard(it)"))
    }

    @Test
    fun `player dialog role chips are clickable surfaces`() {
        val dialog = code("ui/dialogs/playerdetail/PlayerDetailDialog.kt")
        val section = block(dialog, "private fun RolesSection")
        assertTrue("角色胶囊换成带 onClick 的 Surface（自带水波纹与点击语义）", section.contains("Surface("))
        assertTrue(section.contains("onClick = { onRoleClick(role.name) }"))
        assertTrue("空名角色不可点", section.contains("enabled = !role.name.isNullOrBlank()"))
        assertTrue("弹窗关闭后要上抛导航", dialog.contains("onOpenCard(it)"))
    }

    @Test
    fun `pool cards use the same image animation as the card wiki list`() {
        val pool = code("ui/screens/deckbuilder/DeckPool.kt")
        assertFalse("卡池不再保留首开专用 shimmer 开关", pool.contains("DeckPoolImageWarmup"))
        assertFalse("卡池不再按 Tab 传 shimmer 开关", pool.contains("cardShimmer"))
        assertFalse("卡池不再关闭卡面 crossfade", pool.contains("animateImage = false"))

        val tiles = code("ui/screens/deckbuilder/DeckBuilderTiles.kt")
        assertTrue("卡面统一走 AppImage", tiles.contains("AppImage("))
        assertFalse("卡面不再暴露单独的加载动画开关", tiles.contains("animateImage"))
        assertFalse("卡面不再把 shimmer 作为参数透传", tiles.contains("shimmer = shimmer"))
    }

    @Test
    fun `empty action section has no placeholder text`() {
        val drawer = code("ui/screens/deckbuilder/DeckDrawer.kt")
        assertFalse(drawer.contains("deckbuilder_empty_deck"))
        assertFalse(drawer.contains("还没有牌"))
    }

    @Test
    fun `card detail route carries wiki auto mode and leaves other entries on memory`() {
        val nav = code("ui/navigation/GigiNavHost.kt")
        assertTrue(nav.contains("?initial_tab={initial_tab}"))
        assertTrue("不带参数时不拼空 query", nav.contains("if (initialTab < 0) \"shared/card/\$contentId\""))
        assertTrue(
            "图鉴自巧筛选带 1、非自巧带 0",
            nav.contains("cardDetailRoute(contentId, if (autoMode) 1 else 0)"),
        )
        assertFalse("不再写死组牌器首开技能页", nav.contains("CardDetailTabMemory.lastPage ?: 1"))
        assertTrue(
            "其他入口 -1 由详情页读本次启动记忆",
            nav.contains("cardDetailRoute(contentId)"),
        )

        val wiki = code("ui/screens/cardwiki/CardWikiRoute.kt")
        assertTrue("按当前页筛选判定自巧", wiki.contains("isAutoModeSelection(selections)"))
        assertTrue("自巧标记随卡片上抛", wiki.contains("viewModel.openCard(id, autoMode)"))

        val detail = code("ui/screens/carddetail/CardDetailScreen.kt")
        assertTrue(detail.contains("resolveInitialPage("))
        assertTrue("无自巧不创建 Pager", detail.contains("if (!hasAuto)"))
        assertFalse(
            "无自巧单页不覆盖用户页选择",
            detail.contains("CardDetailTabMemory.remember(CARD_DETAIL_PAGE_STANDARD)"),
        )
        assertTrue("有自巧才创建两页", detail.contains("cardDetailPageCount(hasAuto)"))
        assertTrue("停留即记忆", detail.contains("CardDetailTabMemory.remember(pagerState.settledPage)"))
        assertFalse("旧卡面页必须删除", detail.contains("CoverTab"))

        val face = code("ui/screens/carddetail/CardFaceHeader.kt")
        assertTrue("主体点击要带下载语义标签", face.contains("onClickLabel = downloadLabel"))
        assertEquals(
            "下载事件只挂在卡面主体一次；右下角标参考技能图标只作装饰、不单独挂点击",
            1,
            Regex("onClick = \\{ onDownload\\?\\.invoke\\(\\) \\}").findAll(face).count(),
        )
        assertFalse(
            "右下角标不得再单独挂 clickable",
            face.substringAfter("Alignment.BottomEnd").substringBefore("Surface(").contains("clickable"),
        )
    }
}
