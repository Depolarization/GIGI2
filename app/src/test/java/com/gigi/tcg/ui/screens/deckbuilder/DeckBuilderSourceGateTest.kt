// 组牌器的三语文案齐全 + 源码闸门（V57）。
// 只做字符串检查，不碰 Compose（工程无 Robolectric）。
// 闸门惯例：断言跑在剥掉注释的源码上（注释里提到某符号不算数）；新闸门都做过变异验证（改坏必红、还原必绿）。
package com.gigi.tcg.ui.screens.deckbuilder

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckBuilderSourceGateTest {

    // 🔴 钉死的三语键（V57 期）。V58 / V59 新增文案时同步往这里加——漏了任何一个语言目录都会在这里红
    private val stringKeys = listOf(
        "deckbuilder_entry", "deckbuilder_current_deck", "deckbuilder_role_count", "deckbuilder_action_count",
        "deckbuilder_import", "deckbuilder_import_title", "deckbuilder_import_hint", "deckbuilder_import_paste",
        "deckbuilder_import_done", "deckbuilder_import_done_removed_invalid", "deckbuilder_import_done_removed_mismatch",
        "deckbuilder_import_not_recognized", "deckbuilder_import_invalid", "deckbuilder_clipboard_empty",
        "deckbuilder_clear", "deckbuilder_clear_confirm", "deckbuilder_cleared", "deckbuilder_empty_deck",
        "deckbuilder_unknown_card", "deckbuilder_cards_unavailable",
        "deckbuilder_pool_placeholder_title", "deckbuilder_pool_placeholder_body", "cd_deckbuilder_empty_slot",
    )
    private val locales = listOf("values", "values-en", "values-zh-rTW")

    @Test
    fun `every deck builder string exists in all three locales`() {
        locales.forEach { dir ->
            val file = File("src/main/res/$dir/strings.xml")
            assertTrue("资源文件不存在: ${file.absolutePath}", file.exists())
            val text = file.readText()
            stringKeys.forEach { id -> assertTrue("$dir 缺 $id", text.contains("name=\"$id\"")) }
        }
    }

    @Test
    fun `count strings keep two integer placeholders in every locale`() {
        val pattern = Regex("""name="(deckbuilder_role_count|deckbuilder_action_count)">([^<]*)<""")
        locales.forEach { dir ->
            val found = pattern.findAll(File("src/main/res/$dir/strings.xml").readText()).toList()
            assertEquals("$dir 应恰好有两条计数文案", 2, found.size)
            found.forEach { match ->
                val value = match.groupValues[2]
                assertTrue("$dir ${match.groupValues[1]} 缺第一个整数占位: $value", value.contains("%1\$d"))
                assertTrue("$dir ${match.groupValues[1]} 缺第二个整数占位: $value", value.contains("%2\$d"))
            }
        }
    }

    @Test
    fun `traditional chinese entry is real traditional text not a copy of simplified`() {
        fun value(dir: String): String? = Regex("""name="deckbuilder_entry">([^<]*)<""")
            .find(File("src/main/res/$dir/strings.xml").readText())?.groupValues?.get(1)
        assertEquals("组牌器", value("values"))
        assertEquals("組牌器", value("values-zh-rTW"))
        assertNotEquals(value("values"), value("values-zh-rTW"))
        assertEquals("Deck Builder", value("values-en"))
    }

    // ---- 源码闸门 ----

    private fun code(name: String): String =
        File("src/main/java/com/gigi/tcg/ui/screens/deckbuilder/$name").readLines()
            .filterNot { it.trim().startsWith("//") }
            .joinToString("\n")

    @Test
    fun `drawer is a persistent bottom sheet and back collapses it first`() {
        val route = code("DeckBuilderRoute.kt")
        assertTrue("页面骨架必须是 BottomSheetScaffold（卡池 + 常驻抽屉）", route.contains("BottomSheetScaffold("))
        assertTrue("抽屉不许被拖没：skipHiddenState 必须为 true", route.contains("rememberStandardBottomSheetState(skipHiddenState = true)"))
        assertTrue("展开态系统返回必须先收起抽屉", route.contains("BackHandler(enabled = sheetExpanded)"))
        assertTrue("返回只收起不离开页面", route.contains("sheetState.partialExpand()"))
    }

    @Test
    fun `deck builder screens never hardcode colors or ask the system dark theme`() {
        listOf("DeckBuilderRoute.kt", "DeckDrawer.kt", "DeckBuilderTiles.kt", "DeckImportDialog.kt").forEach { name ->
            val src = code(name)
            assertFalse("$name 不得就地写死颜色", src.contains("Color(0x"))
            assertFalse("$name 判深浅走 colorScheme，不用 isSystemInDarkTheme", src.contains("isSystemInDarkTheme("))
        }
    }

    @Test
    fun `subpage route is registered so the shell draws the title and back arrow`() {
        val nav = File("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt").readText()
        assertTrue(nav.contains("""private const val ROUTE_MY_DECK_BUILDER = "my/deckbuilder""""))
        assertTrue("标题表必须登记（顶栏标题 + 返回箭头都由它给）", nav.contains("ROUTE_MY_DECK_BUILDER to R.string.deckbuilder_entry,"))
        assertTrue(nav.contains("composable(ROUTE_MY_DECK_BUILDER)"))
    }

    @Test
    fun `my page exposes the deck builder entry right below my decks`() {
        val my = File("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt").readText()
        assertTrue(my.contains("label = stringResource(R.string.deckbuilder_entry)"))
        assertTrue(my.contains("onClick = onOpenDeckBuilder"))
        val deckEntry = my.indexOf("label = stringResource(R.string.my_deck_entry)")
        val builderEntry = my.indexOf("label = stringResource(R.string.deckbuilder_entry)")
        assertTrue("组牌器入口应在「我的卡组」之后", deckEntry in 0 until builderEntry)
    }
}
