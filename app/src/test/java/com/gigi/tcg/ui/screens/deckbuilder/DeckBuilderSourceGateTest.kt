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

    // 🔴 钉死的三语键（V57 期 21 键 + V58 期 30 键）。后续期次新增文案时同步往这里加——漏了任何一个语言目录都会在这里红
    private val stringKeys = listOf(
        // V57
        "deckbuilder_entry", "deckbuilder_current_deck", "deckbuilder_role_count", "deckbuilder_action_count",
        "deckbuilder_import", "deckbuilder_import_title", "deckbuilder_import_hint", "deckbuilder_import_paste",
        "deckbuilder_import_done", "deckbuilder_import_done_removed_invalid", "deckbuilder_import_done_removed_mismatch",
        "deckbuilder_import_not_recognized", "deckbuilder_import_invalid", "deckbuilder_clipboard_empty",
        "deckbuilder_clear", "deckbuilder_clear_confirm", "deckbuilder_cleared", "deckbuilder_empty_deck",
        "deckbuilder_unknown_card", "deckbuilder_cards_unavailable", "cd_deckbuilder_empty_slot",
        // V58 卡池
        "deckbuilder_filter_element", "deckbuilder_filter_type", "deckbuilder_filter_tag", "deckbuilder_filter_cost",
        "deckbuilder_filter_all", "deckbuilder_cost_value", "deckbuilder_cost_other",
        "deckbuilder_element_ice", "deckbuilder_element_water", "deckbuilder_element_fire",
        "deckbuilder_element_electric", "deckbuilder_element_grass", "deckbuilder_element_wind",
        "deckbuilder_element_rock",
        "deckbuilder_tag_weapon", "deckbuilder_tag_artifact", "deckbuilder_tag_talent", "deckbuilder_tag_food",
        "deckbuilder_tag_item", "deckbuilder_tag_companion", "deckbuilder_tag_location",
        "deckbuilder_tag_resonance", "deckbuilder_tag_legend", "deckbuilder_tag_other",
        "deckbuilder_pool_empty", "deckbuilder_pool_failed", "deckbuilder_pool_stale",
        "deckbuilder_role_limit_hint", "deckbuilder_action_limit_hint", "deckbuilder_removed_after_role",
        // V59 产出
        "deckbuilder_generate_code", "deckbuilder_export_image", "deckbuilder_code_copied",
        "deckbuilder_incomplete_hint",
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
        listOf("DeckBuilderRoute.kt", "DeckDrawer.kt", "DeckBuilderTiles.kt", "DeckImportDialog.kt", "DeckPool.kt").forEach { name ->
            val src = code(name)
            assertFalse("$name 不得就地写死颜色", src.contains("Color(0x"))
            assertFalse("$name 判深浅走 colorScheme，不用 isSystemInDarkTheme", src.contains("isSystemInDarkTheme("))
        }
    }

    @Test
    fun `card pool grid keys come from stableItemKey`() {
        val pool = code("DeckPool.kt")
        assertTrue("卡池网格的 Lazy key 必须走 stableItemKey（工程规则）", pool.contains("key = { index, card -> stableItemKey(card.id, index) }"))
        assertTrue("卡池筛选必须复用 domain 的纯函数，不得就地重写规则", pool.contains("filterRolePool(") && pool.contains("filterActionPool("))
    }

    @Test
    fun `drawer exposes output actions gated by completeness and reuses the shell export result`() {
        val drawer = code("DeckDrawer.kt")
        assertTrue("抽屉必须有生成分享码按钮", drawer.contains("R.string.deckbuilder_generate_code"))
        assertTrue("抽屉必须有导出卡组图按钮", drawer.contains("R.string.deckbuilder_export_image"))
        // 两个按钮各一处 ⇒ 计数必须 ≥ 2（只删一个按钮的把关时，闸门要红）
        val gatedCount = Regex("enabled = canProduce && !busy && !exporting").findAll(drawer).count()
        assertTrue("两个产出按钮都必须由 canProduce 把关（实际 $gatedCount 处）", gatedCount >= 2)
        val route = code("DeckBuilderRoute.kt")
        // 不能用 `contains("onShowExportResult")`：Route 的 KDoc 里也有这个词，会被误满足
        assertTrue("导出结果必须真正接到主壳出口上", route.contains("onResult = onShowExportResult,"))
        // 两个按钮必须各自挂到真实回调（只放文案不算接上）
        val drawerCall = route.substring(route.indexOf("DeckDrawer("), route.indexOf("content = { bodyPadding"))
        assertTrue("生成按钮必须挂 generateShareCode", drawerCall.contains("onGenerateCode = viewModel::generateShareCode,"))
        assertTrue("导出按钮必须挂 exporter.run", drawerCall.contains("onExportImage = exporter.run,"))
        // 生成成功后必须写剪贴板（否则「已复制」提示是假的）
        assertTrue("生成分享码后要写剪贴板", route.contains("clipboard.setText(AnnotatedString(notice.code))"))
        // 导出动作必须真的把结果回抛给 Route（只传回调、exporter 内部自造提示也能让上面三条绿）
        val exporter = code("DeckExport.kt")
        assertTrue("导出结果必须回抛 onResult(deckExportFeedback(...))", exporter.contains("onResult(deckExportFeedback("))
    }

    @Test
    fun `drawer wires long press removal all the way down to action stacks`() {
        // V58 静态验收 R1：onRemoveOne 曾在 ActionStackGrid 断链（长按减 1 对行动牌失效）。JVM 测试摸不到 UI，
        // 用源码闸门钉住这条接线。⚠ 断言要挑「只有正确实现才满足」的：DeckDrawer 自己的签名也含
        // `onRemoveOne: (Int) -> Unit`，所以必须**限定在 ActionStackGrid 的签名块内**检查。
        val drawer = code("DeckDrawer.kt")
        val gridStart = drawer.indexOf("private fun ActionStackGrid(")
        assertTrue("找不到 ActionStackGrid 的定义", gridStart >= 0)
        val gridSignature = drawer.substring(gridStart, drawer.indexOf(") {", gridStart))
        assertTrue("ActionStackGrid 的签名必须含 onRemoveOne", gridSignature.contains("onRemoveOne: (Int) -> Unit"))
        // 调用处（DeckDrawer → ActionStackGrid）与槽位（ActionStackGrid → SlotCell）各要传一次 ⇒ 至少 2 处
        val passThroughCount = Regex("onRemoveOne = onRemoveOne,").findAll(drawer).count()
        assertTrue("onRemoveOne 必须从调用处与槽位各传一次（实际 $passThroughCount 处）", passThroughCount >= 2)
        assertTrue("槽位必须把 onRemoveOne 挂到 onLongClick", drawer.contains("onLongClick = onRemoveOne?.let"))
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
